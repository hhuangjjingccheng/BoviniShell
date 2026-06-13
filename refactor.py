import os
import glob

# Move files
java_dir = "src/main/java/com/jgl/mobaxtermfx"
controller_dir = os.path.join(java_dir, "controller")
os.makedirs(controller_dir, exist_ok=True)

controllers = glob.glob(f"{java_dir}/*Controller.java")
for file_path in controllers:
    base_name = os.path.basename(file_path)
    new_path = os.path.join(controller_dir, base_name)
    os.rename(file_path, new_path)
    
    # Read and update package
    with open(new_path, "r", encoding="utf-8") as f:
        content = f.read()
    content = content.replace("package com.jgl.mobaxtermfx;", "package com.jgl.mobaxtermfx.controller;")
    with open(new_path, "w", encoding="utf-8") as f:
        f.write(content)
        
# Update FXML files
fxml_files = glob.glob("src/main/resources/fxml/*.fxml")
for file_path in fxml_files:
    with open(file_path, "r", encoding="utf-8") as f:
        content = f.read()
    content = content.replace('fx:controller="com.jgl.mobaxtermfx.', 'fx:controller="com.jgl.mobaxtermfx.controller.')
    with open(file_path, "w", encoding="utf-8") as f:
        f.write(content)

# Update other java files
key_manager_file = "src/main/java/com/jgl/mobaxtermfx/plugin/keymanager/KeyManagerDialog.java"
if os.path.exists(key_manager_file):
    with open(key_manager_file, "r", encoding="utf-8") as f:
        content = f.read()
    content = content.replace("import com.jgl.mobaxtermfx.MainController;", "import com.jgl.mobaxtermfx.controller.MainController;")
    with open(key_manager_file, "w", encoding="utf-8") as f:
        f.write(content)

print("Refactor complete.")
