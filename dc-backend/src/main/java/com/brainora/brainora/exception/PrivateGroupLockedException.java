package com.brainora.brainora.exception;

public class PrivateGroupLockedException extends RuntimeException {

    private final Long groupId;
    private final String groupName;
    private final boolean joinRequired;
    private final String inviteCode;

    public PrivateGroupLockedException(
            Long groupId,
            String groupName,
            boolean joinRequired,
            String inviteCode,
            String message
    ) {
        super(message);
        this.groupId = groupId;
        this.groupName = groupName;
        this.joinRequired = joinRequired;
        this.inviteCode = inviteCode;
    }

    public Long getGroupId() { return groupId; }
    public String getGroupName() { return groupName; }
    public boolean isJoinRequired() { return joinRequired; }
    public String getInviteCode() { return inviteCode; }
}
