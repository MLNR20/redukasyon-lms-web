package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Award;
import java.util.Optional;

public class AwardRepository extends GenericRepository<Award> {

    public AwardRepository() {
        super(Award.class);
    }

    /**
     * Creates or updates an award whose name no other live award has. Retiring an award frees its name.
     *
     * @throws LiveRowRules.NameTakenException if the name is taken
     */
    public Award saveWithUniqueName(Award award) {
        return inTransaction(em -> {
            LiveRowRules.requireUniqueName(em, Award.class, "name", award.getName(), award.getId(), null, null);
            if (award.getId() == null) {
                em.persist(award);
                return award;
            }
            return em.merge(award);
        });
    }

    /** Includes retired awards: a code stays reserved for ever. */
    public Optional<Award> findByCodeIncludingDeleted(String code) {
        return findOneByIncludingDeleted("code", code);
    }
}
