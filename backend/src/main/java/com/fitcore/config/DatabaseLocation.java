package com.fitcore.config;

import java.nio.file.Path;

public record DatabaseLocation(Path path, String environment) {
    public String jdbcUrl() {
        return "jdbc:sqlite:" + path.toUri().toASCIIString();
    }
}
