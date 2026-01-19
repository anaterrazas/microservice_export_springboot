package com.example.generator.model;

import java.util.List;

public record ClassDef(
        String id,
        String name,
        List<Attribute> attributes) {
}
