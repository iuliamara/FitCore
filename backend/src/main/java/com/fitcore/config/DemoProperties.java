package com.fitcore.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("fitcore.demo")
public record DemoProperties(boolean enabled, String password, String referenceDate, int days, String zone) {
    @Override
    public String toString() {
        return "DemoProperties[enabled=" + enabled + ", password=<redacted>]";
    }
}
