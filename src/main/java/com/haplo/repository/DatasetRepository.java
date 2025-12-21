package com.haplo.repository;

import com.haplo.entity.Dataset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DatasetRepository extends JpaRepository<Dataset, Long> {
    @Query("SELECT d FROM Dataset d WHERE d.userId = :userId OR d.isPublic = 1 ORDER BY d.uploadTime DESC")
    List<Dataset> findUserVisibleDatasets(@Param("userId") Long userId);
}