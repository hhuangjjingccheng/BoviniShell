import os
import re

directory = "/Users/hhuangjjingccheng/Projects/mobaxterm/MobaxtermFX/src/main/java"

class_pattern = re.compile(r'\b(com\.jgl\.mobaxtermfx\.(?:[a-z0-9_]+\.)*([A-Z][a-zA-Z0-9_]*))\b')

for root, dirs, files in os.walk(directory):
    for file in files:
        if file.endswith(".java"):
            path = os.path.join(root, file)
            with open(path, "r", encoding="utf-8") as f:
                lines = f.readlines()
            
            imports_to_add = set()
            new_lines = []
            modified = False
            
            for line in lines:
                if line.strip().startswith("package ") or line.strip().startswith("import "):
                    new_lines.append(line)
                    continue
                
                # find all matches
                matches = class_pattern.findall(line)
                new_line = line
                for full_class, class_name in matches:
                    new_line = new_line.replace(full_class, class_name)
                    imports_to_add.add(full_class)
                    modified = True
                
                new_lines.append(new_line)
                
            if modified:
                # Find the package line to insert imports after
                insert_idx = 0
                for i, line in enumerate(new_lines):
                    if line.strip().startswith("package "):
                        insert_idx = i + 1
                        break
                
                existing_imports = [line for line in new_lines if line.strip().startswith("import ")]
                
                import_statements = []
                for imp in imports_to_add:
                    imp_stmt = f"import {imp};\n"
                    # Avoid duplicate imports
                    already_imported = any(imp_stmt.strip() == el.strip() for el in existing_imports)
                    if not already_imported:
                        import_statements.append(imp_stmt)
                        
                if import_statements:
                    new_lines[insert_idx:insert_idx] = ["\n"] + import_statements
                    
                with open(path, "w", encoding="utf-8") as f:
                    f.writelines(new_lines)

print("FQN replacement complete.")
