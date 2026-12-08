package com.brainora.brainora.dto;

import jakarta.validation.constraints.NotBlank;

public class RegisterVerifyRequest {

    @NotBlank(message = "Pending registration id is required")
    private String pendingId;

    @NotBlank(message = "Verification code is required")
    private String code;

    public String getPendingId() { return pendingId; }
    public void setPendingId(String pendingId) { this.pendingId = pendingId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
