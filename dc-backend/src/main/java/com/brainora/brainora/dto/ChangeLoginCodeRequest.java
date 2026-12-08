package com.brainora.brainora.dto;

import jakarta.validation.constraints.NotBlank;

public class ChangeLoginCodeRequest {

    @NotBlank(message = "Current login code is required")
    private String currentCode;

    @NotBlank(message = "Account password is required")
    private String password;

    @NotBlank(message = "New login code is required")
    private String newCode;

    @NotBlank(message = "Confirm new login code is required")
    private String confirmNewCode;

    public String getCurrentCode() { return currentCode; }
    public void setCurrentCode(String currentCode) { this.currentCode = currentCode; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getNewCode() { return newCode; }
    public void setNewCode(String newCode) { this.newCode = newCode; }
    public String getConfirmNewCode() { return confirmNewCode; }
    public void setConfirmNewCode(String confirmNewCode) { this.confirmNewCode = confirmNewCode; }
}
