package com.fitcore.dto.business;

public record AdminDashboardResponse(long totalUsers, long activeMembers, long monthlyRevenueBani,
        long subscriptionsPurchasedThisMonth, long upcomingClasses, long totalTrainers,
        String month, String timeZone, String currency, boolean sandbox) {}
