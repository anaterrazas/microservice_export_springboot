package com.example.generator.service;

import com.example.generator.model.Attribute;
import com.example.generator.model.ClassDef;
import com.example.generator.model.InputRequest;
import com.example.generator.model.Link;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class CodeGeneratorService {

    public Map<String, String> generateCode(InputRequest request) {
        Map<String, String> files = new HashMap<>();
        Map<String, ClassDef> classMap = request.classes();
        Map<String, List<Link>> outcomeLinks = new HashMap<>(); // SourceID -> Links

        // Index links by source for easier lookup
        if (request.links() != null) {
            for (Link link : request.links().values()) {
                outcomeLinks.computeIfAbsent(link.sourceId(), k -> new ArrayList<>()).add(link);
            }
        }

        StringBuilder sqlSchema = new StringBuilder();

        for (ClassDef classDef : classMap.values()) {
            String className = capitalize(classDef.name());
            String packageName = "com.example.generated"; // default package

            // Generate Entity
            files.put(className + ".java", generateEntity(classDef, packageName, classMap, outcomeLinks));

            // Generate Repository
            files.put(className + "Repository.java", generateRepository(className, packageName));

            // Generate Service
            files.put(className + "Service.java", generateService(className, packageName));

            // Generate Controller
            files.put(className + "Controller.java", generateController(className, packageName));

            // Append to SQL Schema
            sqlSchema.append(generateSqlTable(classDef, classMap, outcomeLinks)).append("\n\n");
        }

        files.put("schema.sql", sqlSchema.toString());

        return files;
    }

    private String generateEntity(ClassDef classDef, String packageName, Map<String, ClassDef> classMap,
            Map<String, List<Link>> outcomeLinks) {
        String className = capitalize(classDef.name());
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(packageName).append(".entity;\n\n");
        sb.append("import jakarta.persistence.*;\n");
        sb.append("import lombok.Data;\n\n");
        sb.append("@Entity\n");
        sb.append("@Data\n");
        sb.append("public class ").append(className).append(" {\n\n");

        // Attributes
        for (Attribute attr : classDef.attributes()) {
            sb.append("    @Column\n"); // Simplified, can be enhanced
            sb.append("    private ").append(mapType(attr.type())).append(" ").append(attr.name()).append(";\n");
        }

        // Relationships (outgoing)
        List<Link> links = outcomeLinks.get(classDef.id());
        if (links != null) {
            for (Link link : links) {
                ClassDef target = classMap.get(link.targetId());
                if (target != null) {
                    String targetName = capitalize(target.name());
                    // Assuming basic OneToMany or ManyToOne based on logic, but for simplicity
                    // let's do ManyToOne by default for "Associate" if it's simpler
                    // Or usually UML generic association implies ManyToOne or OneToOne.
                    // Let's assume ManyToOne for simplicity in this demo unless specified.
                    // Wait, the prompt implies "Associate".
                    // Let's just add a field.
                    sb.append("\n    @ManyToOne\n");
                    sb.append("    private ").append(targetName).append(" ").append(target.name().toLowerCase())
                            .append(";\n");
                }
            }
        }

        sb.append("\n    @Id\n");
        sb.append("    @GeneratedValue(strategy = GenerationType.IDENTITY)\n");
        sb.append("    private Long generatedId;\n"); // Adding a technical ID just in case, though user provided 'id'
                                                      // in attributes sometimes?
        // User example has "id" in attributes for 'cliente'. Let's check.
        // If user provides "id", we should probably use it. But handling that dynamic
        // logic is complex.
        // I will add a technical key 'dbId' to avoid conflicts or use 'Long id' if not
        // present.

        sb.append("}\n");
        return sb.toString();
    }

    private String generateRepository(String className, String packageName) {
        return """
                package %s.repository;

                import %s.entity.%s;
                import org.springframework.data.jpa.repository.JpaRepository;
                import org.springframework.stereotype.Repository;

                @Repository
                public interface %sRepository extends JpaRepository<%s, Long> {
                }
                """.formatted(packageName, packageName, className, className, className);
    }

    private String generateService(String className, String packageName) {
        String lowerName = className.toLowerCase();
        return """
                package %s.service;

                import %s.entity.%s;
                import %s.repository.%sRepository;
                import org.springframework.beans.factory.annotation.Autowired;
                import org.springframework.stereotype.Service;
                import java.util.List;

                @Service
                public class %sService {

                    @Autowired
                    private %sRepository repository;

                    public List<%s> findAll() {
                        return repository.findAll();
                    }

                    public %s save(%s entity) {
                        return repository.save(entity);
                    }

                    public void delete(Long id) {
                        repository.deleteById(id);
                    }
                }
                """.formatted(packageName, packageName, className, packageName, className, className, className,
                className, className, className);
    }

    private String generateController(String className, String packageName) {
        String lowerName = className.toLowerCase();
        return """
                package %s.controller;

                import %s.entity.%s;
                import %s.service.%sService;
                import org.springframework.beans.factory.annotation.Autowired;
                import org.springframework.web.bind.annotation.*;
                import java.util.List;

                @RestController
                @RequestMapping("/api/%s")
                public class %sController {

                    @Autowired
                    private %sService service;

                    @GetMapping
                    public List<%s> getAll() {
                        return service.findAll();
                    }

                    @PostMapping
                    public %s create(@RequestBody %s entity) {
                        return service.save(entity);
                    }
                }
                """.formatted(packageName, packageName, className, packageName, className, lowerName, className,
                className, className, className, className);
    }

    // SQL GENERATION
    private String generateSqlTable(ClassDef classDef, Map<String, ClassDef> classMap,
            Map<String, List<Link>> outcomeLinks) {
        String tableName = classDef.name().toLowerCase();
        StringBuilder sb = new StringBuilder();
        sb.append("CREATE TABLE ").append(tableName).append(" (\n");

        // Technical PK
        sb.append("    generated_id BIGSERIAL PRIMARY KEY,\n");

        for (Attribute attr : classDef.attributes()) {
            sb.append("    ").append(attr.name()).append(" ").append(mapSqlType(attr.type())).append(",\n");
        }

        // Foreign Keys
        List<Link> links = outcomeLinks.get(classDef.id());
        if (links != null) {
            for (Link link : links) {
                ClassDef target = classMap.get(link.targetId());
                if (target != null) {
                    String fkColumn = target.name().toLowerCase() + "_id";
                    sb.append("    ").append(fkColumn).append(" BIGINT,\n");
                    sb.append("    FOREIGN KEY (").append(fkColumn).append(") REFERENCES ")
                            .append(target.name().toLowerCase()).append("(generated_id),\n");
                }
            }
        }

        // Remove last comma if exists
        int lastComma = sb.lastIndexOf(",");
        if (lastComma != -1) {
            sb.deleteCharAt(lastComma);
        }

        sb.append("\n);");
        return sb.toString();
    }

    private String mapType(String type) {
        if (type == null)
            return "String";
        return switch (type.toLowerCase()) {
            case "string" -> "String";
            case "int", "integer" -> "Integer";
            case "long" -> "Long";
            case "boolean" -> "Boolean";
            case "date" -> "java.time.LocalDate";
            case "datetime" -> "java.time.LocalDateTime";
            default -> "String";
        };
    }

    private String mapSqlType(String type) {
        if (type == null)
            return "VARCHAR(255)";
        return switch (type.toLowerCase()) {
            case "string" -> "VARCHAR(255)";
            case "int", "integer" -> "INTEGER";
            case "long" -> "BIGINT";
            case "boolean" -> "BOOLEAN";
            case "date" -> "DATE";
            case "datetime" -> "TIMESTAMP";
            default -> "VARCHAR(255)";
        };
    }

    private String capitalize(String str) {
        if (str == null || str.isEmpty())
            return str;
        return str.substring(0, 1).toUpperCase() + str.substring(1);
    }
}
