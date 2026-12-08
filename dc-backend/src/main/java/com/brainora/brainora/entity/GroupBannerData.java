package com.brainora.brainora.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "group_banners")
public class GroupBannerData {

    @Id
    @Column(name = "group_id")
    private Long groupId;

    @Column(name = "content_type", nullable = false, length = 80)
    private String contentType;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "data", nullable = false, columnDefinition = "bytea")
    private byte[] data;

    protected GroupBannerData() {
    }

    public GroupBannerData(Long groupId, String contentType, byte[] data) {
        this.groupId = groupId;
        this.contentType = contentType;
        this.data = data;
    }

    public Long getGroupId() { return groupId; }
    public String getContentType() { return contentType; }
    public byte[] getData() { return data; }
}
