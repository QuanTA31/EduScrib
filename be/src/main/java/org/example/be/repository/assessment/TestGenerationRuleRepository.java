package org.example.be.repository.assessment;

import org.example.be.entity.assessment.TestGenerationRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TestGenerationRuleRepository extends JpaRepository<TestGenerationRule, Long> {

    /** Generation matrix rows of a test. */
    List<TestGenerationRule> findByTestId(Long testId);

    /** Deletes the generation matrix of a test before it is replaced. */
    @Modifying(flushAutomatically = true)
    @Query("delete from TestGenerationRule r where r.testId = :testId")
    int deleteByTestId(Long testId);
}
