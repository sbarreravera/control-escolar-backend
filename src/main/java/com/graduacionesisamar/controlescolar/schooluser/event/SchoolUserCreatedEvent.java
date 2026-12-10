package com.graduacionesisamar.controlescolar.schooluser.event;

/** In-memory notification data; never persist or log the initial password. */
public record SchoolUserCreatedEvent(
        Long userId,
        String recipientEmail,
        String fullName,
        String schoolName,
        String initialPassword
) {
    @Override
    public String toString() {
        return "SchoolUserCreatedEvent[userId=" + userId + "]";
    }
}
