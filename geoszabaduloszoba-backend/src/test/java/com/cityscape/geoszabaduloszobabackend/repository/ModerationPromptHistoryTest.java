package com.cityscape.geoszabaduloszobabackend.repository;

import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity.ProposalAttempt;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
class ModerationPromptHistoryTest {
    @Autowired EntityManager em;

    @Test
    void retainsEvidenceAndResultsAcrossProcessingSteps() {
        var version = new ModerationPromptVersionEntity();
        version.setSourceDecisionId(12L);
        version.setSourceReportId(23L);
        version.setAttempts(1);
        version.getHistory().put(1, new ProposalAttempt("első idézet", "első szabály"));
        em.persist(version);
        Long id = version.getId();
        em.flush();
        em.clear();

        var resumed = em.find(ModerationPromptVersionEntity.class, id);
        resumed.completeAttempt("Sikertelen kontroll");
        resumed.setAttempts(2);
        resumed.getHistory().put(2, new ProposalAttempt("második idézet", "új szabály"));
        resumed.completeAttempt("ACTIVE");
        em.flush();
        em.clear();

        var history = em.find(ModerationPromptVersionEntity.class, id).getHistory();
        assertEquals("első idézet", history.get(1).getEvidence());
        assertEquals("Sikertelen kontroll", history.get(1).getOutcome());
        assertEquals("új szabály", history.get(2).getGuidance());
        assertEquals("ACTIVE", history.get(2).getOutcome());
    }
}
