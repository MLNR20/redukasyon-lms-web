package com.mycompany.lms_redukasyon.repositories;

import com.mycompany.lms_redukasyon.models.Award;
import java.util.Optional;

public class AwardRepository extends GenericRepository<Award> {

    public AwardRepository() {
        super(Award.class);
    }

    /** Includes retired awards: a code stays reserved for ever. */
    public Optional<Award> findByCodeIncludingDeleted(String code) {
        return findOneByIncludingDeleted("code", code);
    }
}
