import os
import re

files_to_check = [
    "FolderTabBarController.java",
    "FarRightBarController.java",
    "TopBarController.java",
    "CommandEditorController.java",
    "FarLeftBarController.java",
    "TerminalAreaController.java"
]

base_dir = "/Users/hhuangjjingccheng/Projects/mobaxterm/MobaxtermFX/src/main/java/com/jgl/mobaxtermfx/controller"

for f in files_to_check:
    path = os.path.join(base_dir, f)
    with open(path, "r") as file:
        content = file.read()
    
    # Replace fully qualified name
    content = content.replace("com.jgl.mobaxtermfx.utils.SvgUtils", "SvgUtils")
    
    # Add import if missing
    if "import com.jgl.mobaxtermfx.utils.SvgUtils;" not in content:
        content = re.sub(r'(package com\.jgl\.mobaxtermfx\.controller;\n)', r'\1\nimport com.jgl.mobaxtermfx.utils.SvgUtils;\n', content)
        
    with open(path, "w") as file:
        file.write(content)

# Process ExpandableSearchBox.java separately
box_path = "/Users/hhuangjjingccheng/Projects/mobaxterm/MobaxtermFX/src/main/java/com/jgl/mobaxtermfx/components/ExpandableSearchBox.java"
with open(box_path, "r") as file:
    content = file.read()

content = content.replace("com.jgl.mobaxtermfx.utils.SvgUtils", "SvgUtils")

if "import com.jgl.mobaxtermfx.utils.SvgUtils;" not in content:
    content = re.sub(r'(package com\.jgl\.mobaxtermfx\.components;\n)', r'\1\nimport com.jgl.mobaxtermfx.utils.SvgUtils;\n', content)

with open(box_path, "w") as file:
    file.write(content)

print("Replacement complete.")
