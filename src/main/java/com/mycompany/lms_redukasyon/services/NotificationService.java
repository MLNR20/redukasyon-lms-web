package com.mycompany.lms_redukasyon.services;

import com.mycompany.lms_redukasyon.models.Notification;
import com.mycompany.lms_redukasyon.models.NotificationType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.models.UserType;
import com.mycompany.lms_redukasyon.repositories.NotificationRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.util.Json;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * The one place the rest of the app calls to tell a user something:
 * {@code NotificationService.notifyUser(...)} stores the notification and, if the user is online,
 * pushes it live through {@link NotificationHub}.
 * The "quietly" variants never throw: a failed notification must not break the action that caused it.
 */
public final class NotificationService {

    private static final Logger LOG = Logger.getLogger(NotificationService.class.getName());

    /** Relative in-app paths only: no scheme, no "//host", no spaces or quotes. */
    private static final Pattern SAFE_LINK = Pattern.compile("^[A-Za-z0-9_][A-Za-z0-9_./?=&%#-]{0,254}$");

    private static final NotificationRepository NOTIFICATIONS = new NotificationRepository();
    private static final UserRepository USERS = new UserRepository();

    private NotificationService() {
    }

    /**
     * Stores a notification for {@code userId} and pushes it live. All text is plain text.
     * Over-long text is cut; a link that is not a relative in-app path is dropped.
     *
     * @return the saved notification, or null if the user does not exist (or is deleted)
     */
    public static Notification notifyUser(Long userId, NotificationType type, String title, String message, String link) {
        User user = userId == null ? null : USERS.findById(userId).orElse(null);
        if (user == null) {
            return null;
        }
        Notification saved = NOTIFICATIONS.save(new Notification(user, type,
                cut(title, Notification.MAX_TITLE), cut(message, Notification.MAX_MESSAGE), safeLink(link)));
        NotificationHub.INSTANCE.sendToUser(userId, pushJson(saved, NOTIFICATIONS.countUnread(userId)));
        return saved;
    }

    /** Same, but logs instead of throwing. */
    public static void notifyUserQuietly(Long userId, NotificationType type, String title, String message, String link) {
        try {
            notifyUser(userId, type, title, message, link);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not send a notification", e);
        }
    }

    /** Tells every active admin except {@code exceptUserId} (the person who did it). Never throws. */
    public static void notifyAdminsQuietly(Long exceptUserId, NotificationType type, String title, String message, String link) {
        try {
            for (User admin : USERS.findActiveByRoleNames(UserType.ADMIN.name())) {
                if (!admin.getId().equals(exceptUserId)) {
                    notifyUserQuietly(admin.getId(), type, title, message, link);
                }
            }
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not notify the admins", e);
        }
    }

    /** Tells the user's open connections the unread count changed (read / dismissed in another tab). */
    public static void pushUnread(Long userId) {
        NotificationHub.INSTANCE.sendToUser(userId, "{\"type\":\"unread\",\"unread\":" + NOTIFICATIONS.countUnread(userId) + "}");
    }

    // ------------------------------------------------------------------ JSON

    public static String toJson(Notification n) {
        return "{\"id\":" + n.getId()
                + ",\"type\":" + Json.quote(n.getType().name())
                + ",\"title\":" + Json.quote(n.getTitle())
                + ",\"message\":" + Json.quote(n.getMessage())
                + ",\"link\":" + (n.getLink() == null ? "null" : Json.quote(n.getLink()))
                + ",\"read\":" + n.isRead()
                + ",\"dateCreated\":" + Json.quote(String.valueOf(n.getDateCreated())) + "}";
    }

    /** The message pushed over the socket when a new notification arrives. */
    public static String pushJson(Notification n, long unread) {
        return "{\"type\":\"notification\",\"unread\":" + unread + ",\"notification\":" + toJson(n) + "}";
    }

    // ------------------------------------------------------------------ helpers

    public static String safeLink(String link) {
        String l = link == null ? "" : link.trim();
        return SAFE_LINK.matcher(l).matches() ? l : null;
    }

    private static String cut(String s, int max) {
        String t = s == null ? "" : s.trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }
}
