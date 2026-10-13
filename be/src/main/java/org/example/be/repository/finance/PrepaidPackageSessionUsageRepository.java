package org.example.be.repository.finance;

import org.example.be.entity.finance.PrepaidPackageSessionUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface PrepaidPackageSessionUsageRepository extends JpaRepository<PrepaidPackageSessionUsage, Long> {

    /** Session usages charged to the given packages. */
    List<PrepaidPackageSessionUsage> findByPackageIdIn(Collection<Long> packageIds);

    /** Deletes all usages of the given packages before they are recomputed. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("delete from PrepaidPackageSessionUsage u where u.packageId in :packageIds")
    int deleteByPackageIds(Collection<Long> packageIds);
}
