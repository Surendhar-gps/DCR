package com.brainora.brainora.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.ResourceFileData;

@Repository
public interface ResourceFileRepository
        extends JpaRepository<ResourceFileData, Long> {

    // Ids of the resources whose file is stored in the database.
    // Only the ids are read, never the file bytes.
    @Query("select f.resourceId from ResourceFileData f")
    List<Long> findAllResourceIds();

    // Reads only a slice of the file from PostgreSQL (start is 1-based).
    // This lets a video start after the first slice instead of waiting for
    // the whole file to be read out of the database.
    @Query(
            value = "select substr(data, :start, :length) "
                    + "from resource_files where resource_id = :id",
            nativeQuery = true
    )
    byte[] readChunk(
            @Param("id") Long id,
            @Param("start") int start,
            @Param("length") int length
    );
}