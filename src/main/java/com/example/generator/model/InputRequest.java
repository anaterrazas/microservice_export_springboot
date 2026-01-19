package com.example.generator.model;

import java.util.List;
import java.util.Map;

public record InputRequest(
        Map<String, ClassDef> classes,
        Map<String, Link> links) {
}
