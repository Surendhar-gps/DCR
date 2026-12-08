package com.brainora.brainora.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Holds the raw bytes of a resource file (used for MP4 videos).
 *
 * The bytes live in their own table on purpose. If they were a column of
 * StudyResource, every "get all resources" query would load every video
 * into memory. This table is only read when someone previews or
 * downloads one file.
 *
 * The id is the same number as study_resources.id.
 */
@Entity
@Table(name = "resource_files")
public class ResourceFileData {

    @Id
    @Column(name = "resource_id")
    private Long resourceId;

    // PostgreSQL "bytea". Do NOT add @Lob here: on PostgreSQL, Hibernate 6
    // would turn it into an "oid" large object, which needs extra handling.
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "data", nullable = false, columnDefinition = "bytea")
    private byte[] data;

    protected ResourceFileData() {
        // required by JPA
    }

    public ResourceFileData(Long resourceId, byte[] data) {
        this.resourceId = resourceId;
        this.data = data;
    }

    public Long getResourceId() {
        return resourceId;
    }

    public byte[] getData() {
        return data;
    }
}