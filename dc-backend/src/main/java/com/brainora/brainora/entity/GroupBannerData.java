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

    @Column(name = "thumb_content_type", length = 80)
    private String thumbContentType;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "thumb_data", columnDefinition = "bytea")
    private byte[] thumbData;

    @Column(name = "version")
    private Long version = 1L;

    protected GroupBannerData() {
    }

    public GroupBannerData(Long groupId, String contentType, byte[] data) {
        this.groupId = groupId;
        this.contentType = contentType;
        this.data = data;
    }

    public GroupBannerData(Long groupId, String contentType, byte[] data, String thumbContentType, byte[] thumbData, long version) {
        this.groupId = groupId;
        this.contentType = contentType;
        this.data = data;
        this.thumbContentType = thumbContentType;
        this.thumbData = thumbData;
        this.version = version;
    }

    public Long getGroupId() { return groupId; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public byte[] getData() { return data; }
    public void setData(byte[] data) { this.data = data; }
    public String getThumbContentType() { return thumbContentType; }
    public void setThumbContentType(String thumbContentType) { this.thumbContentType = thumbContentType; }
    public byte[] getThumbData() { return thumbData; }
    public void setThumbData(byte[] thumbData) { this.thumbData = thumbData; }
    public long getVersion() { return version == null ? 1L : version; }
    public void setVersion(long version) { this.version = version; }
}
