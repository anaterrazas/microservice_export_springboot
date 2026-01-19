from flask import Flask, request, jsonify
import json

app = Flask(__name__)

def map_type(t):
    if not t: return "String"
    t = t.lower()
    mapping = {
        "string": "String",
        "int": "Integer",
        "integer": "Integer",
        "long": "Long",
        "boolean": "Boolean",
        "date": "java.time.LocalDate",
        "datetime": "java.time.LocalDateTime"
    }
    return mapping.get(t, "String")

def map_sql_type(t):
    if not t: return "VARCHAR(255)"
    t = t.lower()
    mapping = {
        "string": "VARCHAR(255)",
        "int": "INTEGER",
        "integer": "INTEGER",
        "long": "BIGINT",
        "boolean": "BOOLEAN",
        "date": "DATE",
        "datetime": "TIMESTAMP"
    }
    return mapping.get(t, "VARCHAR(255)")

def capitalize(s):
    if not s: return ""
    return s[0].upper() + s[1:]

@app.route('/generate', methods=['POST'])
def generate():
    data = request.json
    classes = data.get('classes', {})
    links = data.get('links', {})
    
    # Process links: sourceId -> list of links
    outcome_links = {}
    if links:
        for l in links.values():
            src = l.get('sourceId')
            if src not in outcome_links:
                outcome_links[src] = []
            outcome_links[src].append(l)

    files = {}
    sql_creates = []
    sql_alters = []

    for cls_id, cls_def in classes.items():
        name = cls_def.get('name', 'Unknown')
        class_name = capitalize(name)
        package_name = "com.example.generated"
        
        # Entity
        entity_code = generate_entity(cls_def, package_name, classes, outcome_links)
        files[f"{class_name}.java"] = entity_code
        
        # Repo
        repo_code = generate_repo(class_name, package_name)
        files[f"{class_name}Repository.java"] = repo_code
        
        # Service
        service_code = generate_service(class_name, package_name)
        files[f"{class_name}Service.java"] = service_code
        
        # Controller
        controller_code = generate_controller(class_name, package_name)
        files[f"{class_name}Controller.java"] = controller_code
        
        # SQL
        create_sql, alter_sql = generate_sql(cls_def, classes, outcome_links)
        sql_creates.append(create_sql)
        if alter_sql:
            sql_alters.append(alter_sql)

    files['schema.sql'] = "\n\n".join(sql_creates + sql_alters)
    
    # Create ZIP
    import io
    import zipfile
    from flask import send_file

    memory_file = io.BytesIO()
    with zipfile.ZipFile(memory_file, 'w', zipfile.ZIP_DEFLATED) as zf:
        for filename, content in files.items():
            zf.writestr(filename, content)
    
    memory_file.seek(0)
    
    return send_file(
        memory_file,
        mimetype='application/zip',
        as_attachment=True,
        download_name='generated_code.zip'
    )

def generate_entity(cls_def, pkg, classes_map, outcome_links):
    name = capitalize(cls_def.get('name'))
    attrs = cls_def.get('attributes', [])
    cls_id = cls_def.get('id')
    
    lines = []
    lines.append(f"package {pkg}.entity;")
    lines.append("")
    lines.append("import jakarta.persistence.*;")
    lines.append("import lombok.Data;")
    lines.append("")
    lines.append("@Entity")
    lines.append("@Data")
    lines.append(f"public class {name} {{")
    lines.append("")
    lines.append("    @Id")
    lines.append("    @GeneratedValue(strategy = GenerationType.IDENTITY)")
    lines.append("    private Long generatedId;")
    lines.append("")
    
    for attr in attrs:
        aname = attr.get('name')
        atype = map_type(attr.get('type'))
        lines.append(f"    @Column")
        lines.append(f"    private {atype} {aname};")
    
    # Relationships
    my_links = outcome_links.get(cls_id, [])
    for link in my_links:
        target_id = link.get('targetId')
        target_cls = classes_map.get(target_id)
        if target_cls:
            target_name = capitalize(target_cls.get('name'))
            var_name = target_cls.get('name').lower()
            lines.append("")
            lines.append("    @ManyToOne")
            lines.append(f"    private {target_name} {var_name};")

    lines.append("}")
    return "\n".join(lines)

def generate_repo(name, pkg):
    return f"""package {pkg}.repository;

import {pkg}.entity.{name};
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface {name}Repository extends JpaRepository<{name}, Long> {{
}}
"""

def generate_service(name, pkg):
    lower = name.lower()
    return f"""package {pkg}.service;

import {pkg}.entity.{name};
import {pkg}.repository.{name}Repository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class {name}Service {{

    @Autowired
    private {name}Repository repository;

    public List<{name}> findAll() {{
        return repository.findAll();
    }}

    public {name} save({name} entity) {{
        return repository.save(entity);
    }}
    
    public void delete(Long id) {{
        repository.deleteById(id);
    }}
}}
"""

def generate_controller(name, pkg):
    lower = name.lower()
    return f"""package {pkg}.controller;

import {pkg}.entity.{name};
import {pkg}.service.{name}Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/{lower}")
public class {name}Controller {{

    @Autowired
    private {name}Service service;

    @GetMapping
    public List<{name}> getAll() {{
        return service.findAll();
    }}

    @PostMapping
    public {name} create(@RequestBody {name} entity) {{
        return service.save(entity);
    }}
}}
"""

def generate_sql(cls_def, classes_map, outcome_links):
    table_name = cls_def.get('name', '').lower()
    attrs = cls_def.get('attributes', [])
    cls_id = cls_def.get('id')
    
    create_lines = []
    create_lines.append(f"CREATE TABLE {table_name} (")
    create_lines.append("    generated_id BIGSERIAL PRIMARY KEY,")
    
    for attr in attrs:
        aname = attr.get('name')
        asql = map_sql_type(attr.get('type'))
        create_lines.append(f"    {aname} {asql},")
    
    # Foreign Keys columns
    my_links = outcome_links.get(cls_id, [])
    alter_lines = []

    for link in my_links:
        target_id = link.get('targetId')
        target_cls = classes_map.get(target_id)
        if target_cls:
            target_name = target_cls.get('name').lower()
            col_name = f"{target_name}_id"
            create_lines.append(f"    {col_name} BIGINT,")
            
            alter_lines.append(f"ALTER TABLE {table_name} ADD CONSTRAINT fk_{table_name}_{target_name} FOREIGN KEY ({col_name}) REFERENCES {target_name}(generated_id);")
            
    # Handle trailing comma
    if create_lines[-1].endswith(','):
        create_lines[-1] = create_lines[-1][:-1]
        
    create_lines.append(");")
    
    return "\n".join(create_lines), "\n".join(alter_lines)

if __name__ == '__main__':
    app.run(port=8080)
