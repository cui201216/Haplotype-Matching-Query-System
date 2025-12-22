package com.haplo.repository;

import com.haplo.entity.Dataset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DatasetRepository extends JpaRepository<Dataset, Long> {
    @Query("SELECT d FROM Dataset d WHERE d.userId = :userId OR d.isPublic = 1 ORDER BY d.uploadTime DESC")
    List<Dataset> findUserVisibleDatasets(@Param("userId") Long userId);


    // 【新增】检查重复文件
    // 逻辑：查找数据库中是否存在 (datasetName = name) 且 (isPublic = 1 OR userId = currentUserId) 的记录
    // 如果返回 count > 0，说明重复了
    @Query("SELECT COUNT(d) > 0 FROM Dataset d WHERE d.datasetName = :name AND (d.isPublic = 1 OR d.userId = :userId)")
    boolean existsDuplicate(@Param("name") String name, @Param("userId") Long userId);
}