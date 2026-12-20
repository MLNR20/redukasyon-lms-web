package com.mycompany.lms_redukasyon.services;

import com.mycompany.lms_redukasyon.repositories.QuizAttemptRepository;
import com.mycompany.lms_redukasyon.repositories.QuizAttemptRepository.AttemptRow;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Works out a student's progression from the quiz attempts that already exist, so nothing extra is stored.
 *
 * <p>How it is counted (shown to students on the Progress page):
 * <ul>
 *   <li><b>XP</b> = the best percentage scored on each quiz attempted (up to 100 per quiz)
 *       + 50 for every quiz passed + 200 for every course completed.</li>
 *   <li>A <b>course is completed</b> when every one of its published quizzes has been passed at least once.</li>
 *   <li><b>Level</b> = floor(sqrt(XP / 100)) + 1, so level 2 needs 100 XP, level 3 needs 400, level 4 needs 900...</li>
 * </ul>
 * Only live, published quizzes count (see {@link QuizAttemptRepository#attemptRows}), and each quiz counts
 * once however many times it was taken.
 */
public final class ProgressionService {

    static final int XP_PER_PASS = 50;
    static final int XP_PER_COURSE = 200;
    private static final int RECENT = 6;

    private ProgressionService() {
    }

    /** Progress in one course. */
    public static final class CourseProgress {
        public final long courseId;
        public final String title;
        public final long totalQuizzes;
        public final long passedQuizzes;
        public final int percent;
        public final int averageBest;

        CourseProgress(long courseId, String title, long total, long passed, int averageBest) {
            this.courseId = courseId;
            this.title = title;
            this.totalQuizzes = total;
            this.passedQuizzes = Math.min(passed, total);
            this.percent = total == 0 ? 0 : (int) Math.round(100.0 * this.passedQuizzes / total);
            this.averageBest = averageBest;
        }
    }

    /** Everything the Progress and Awards pages show about one student. */
    public static final class Stats {
        public final long userId;
        public int xp;
        public int level = 1;
        public int levelStartXp;
        public int nextLevelXp = 100;
        public int passedQuizzes;
        public int attempts;
        public int perfectScores;
        public int coursesCompleted;
        public int averagePercent;
        public final List<CourseProgress> courses = new ArrayList<>();
        public final List<AttemptRow> recent = new ArrayList<>();

        public Stats(long userId) {
            this.userId = userId;
        }
    }

    /** One student's stats. {@code rows} are that student's attempts (oldest first); {@code totals} maps course id to published quizzes. */
    public static Stats compute(long userId, List<AttemptRow> rows, Map<Long, Long> totals) {
        Stats s = new Stats(userId);
        s.attempts = rows.size();

        Map<Long, Integer> bestByQuiz = new HashMap<>();
        Set<Long> passedQuizIds = new HashSet<>();
        Map<Long, Long> quizCourse = new HashMap<>();
        Map<Long, String> courseTitle = new LinkedHashMap<>();
        for (AttemptRow r : rows) {
            Integer best = bestByQuiz.get(r.quizId);
            bestByQuiz.put(r.quizId, best == null ? r.percent() : Math.max(best, r.percent()));
            quizCourse.put(r.quizId, r.courseId);
            courseTitle.put(r.courseId, r.courseTitle);
            if (r.passed) {
                passedQuizIds.add(r.quizId);
            }
            if (r.maxScore > 0 && r.score == r.maxScore) {
                s.perfectScores++;
            }
        }
        s.passedQuizzes = passedQuizIds.size();

        int bestSum = 0;
        for (int best : bestByQuiz.values()) {
            bestSum += best;
        }
        s.averagePercent = bestByQuiz.isEmpty() ? 0 : (int) Math.round((double) bestSum / bestByQuiz.size());

        for (Map.Entry<Long, String> c : courseTitle.entrySet()) {
            long courseId = c.getKey();
            long total = totals.containsKey(courseId) ? totals.get(courseId) : 0;
            long passed = 0;
            int sum = 0;
            int count = 0;
            for (Map.Entry<Long, Long> q : quizCourse.entrySet()) {
                if (q.getValue() == courseId) {
                    count++;
                    sum += bestByQuiz.get(q.getKey());
                    if (passedQuizIds.contains(q.getKey())) {
                        passed++;
                    }
                }
            }
            if (total == 0) {
                continue; // the course lost its published quizzes since
            }
            CourseProgress cp = new CourseProgress(courseId, c.getValue(), total, passed,
                    count == 0 ? 0 : (int) Math.round((double) sum / count));
            s.courses.add(cp);
            if (cp.passedQuizzes >= total) {
                s.coursesCompleted++;
            }
        }

        s.xp = bestSum + XP_PER_PASS * s.passedQuizzes + XP_PER_COURSE * s.coursesCompleted;
        s.level = (int) Math.floor(Math.sqrt(s.xp / 100.0)) + 1;
        s.levelStartXp = 100 * (s.level - 1) * (s.level - 1);
        s.nextLevelXp = 100 * s.level * s.level;

        for (int i = rows.size() - 1; i >= 0 && s.recent.size() < RECENT; i--) {
            s.recent.add(rows.get(i));
        }
        return s;
    }

    /** Stats for one student, reading the database. */
    public static Stats computeFor(long userId, QuizAttemptRepository attempts) {
        return compute(userId, attempts.attemptRows(userId), attempts.publishedQuizCountByCourse());
    }

    /** Stats for every student who has taken a quiz (user id -> stats), in one pass over the attempts. */
    public static Map<Long, Stats> computeAll(QuizAttemptRepository attempts) {
        Map<Long, List<AttemptRow>> byStudent = new LinkedHashMap<>();
        for (AttemptRow r : attempts.attemptRows(null)) {
            List<AttemptRow> list = byStudent.get(r.studentId);
            if (list == null) {
                list = new ArrayList<>();
                byStudent.put(r.studentId, list);
            }
            list.add(r);
        }
        Map<Long, Long> totals = attempts.publishedQuizCountByCourse();
        Map<Long, Stats> out = new LinkedHashMap<>();
        for (Map.Entry<Long, List<AttemptRow>> e : byStudent.entrySet()) {
            out.put(e.getKey(), compute(e.getKey(), e.getValue(), totals));
        }
        return out;
    }
}
