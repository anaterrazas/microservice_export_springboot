package com.example.generator.model;

public record Link(
        String id,
        String kind,
        String sourceId,
        String targetId) {
}
