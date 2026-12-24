package com.softmax.convo.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
@ConfigurationProperties(prefix = "convo.security")
public class ConvoSecurityProperties {

    private boolean enabled = false;
    private String allowedOrigin = "";
    private String appKey = "";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getAllowedOrigin() {
        return allowedOrigin;
    }

    public void setAllowedOrigin(String allowedOrigin) {
        this.allowedOrigin = allowedOrigin;
    }

    public String getAppKey() {
        return appKey;
    }

    public void setAppKey(String appKey) {
        this.appKey = appKey;
    }

    public boolean isValidClient(String originHeader, String appKeyHeader) {
        if (!enabled) {
            return true;
        }
        if (allowedOrigin == null || allowedOrigin.isBlank()
                || appKey == null || appKey.isBlank()) {
            return false;
        }
        if (originHeader == null || appKeyHeader == null) {
            return false;
        }
        boolean originOk = constantTimeEquals(allowedOrigin.trim(), originHeader.trim());
        boolean keyOk = constantTimeEquals(appKey.trim(), appKeyHeader.trim());
        return originOk && keyOk;
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }
}
