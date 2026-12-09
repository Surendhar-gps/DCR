package com.brainora.brainora.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_avatars")
public class UserAvatarData {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, length = 80)
    private String contentType;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(nullable = false, columnDefinition = "bytea")
    private byte[] data;

    @Column(name = "thumb_content_type", length = 80)
    private String thumbContentType;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "thumb_data", columnDefinition = "bytea")
    private byte[] thumbData;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public byte[] getData() { return data; }
    public void setData(byte[] data) { this.data = data; }
    public String getThumbContentType() { return thumbContentType; }
    public void setThumbContentType(String thumbContentType) { this.thumbContentType = thumbContentType; }
    public byte[] getThumbData() { return thumbData; }
    public void setThumbData(byte[] thumbData) { this.thumbData = thumbData; }
}
