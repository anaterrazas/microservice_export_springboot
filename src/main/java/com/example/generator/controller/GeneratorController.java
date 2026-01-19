package com.example.generator.controller;

import com.example.generator.model.InputRequest;
import com.example.generator.service.CodeGeneratorService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/generate")
public class GeneratorController {

    @Autowired
    private CodeGeneratorService generatorService;

    @PostMapping
    public Map<String, String> generate(@RequestBody InputRequest request) {
        return generatorService.generateCode(request);
    }
}
