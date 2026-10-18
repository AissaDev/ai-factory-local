#!/bin/bash
OUTPUT_FILE="REPO_STATE.md"
echo "# 📂 État du Répertoire du Projet - $(date)" > $OUTPUT_FILE
echo "" >> $OUTPUT_FILE
echo "## 🌲 Arborescence des Fichiers" >> $OUTPUT_FILE
echo '```' >> $OUTPUT_FILE
find . -maxdepth 4 -not -path '*/.*' -not -path './node_modules*' -not -path './target*' -not -path './dist*' >> $OUTPUT_FILE
echo '```' >> $OUTPUT_FILE
echo "" >> $OUTPUT_FILE
echo "## 📄 Contenu des Fichiers Source" >> $OUTPUT_FILE
find . -type f \( -name "*.java" -o -name "*.jsx" -o -name "*.py" -o -name "*.yml" -o -name "*.json" -o -name "*.xml" \) \
  -not -path "*/node_modules/*" -not -path "*/target/*" -not -path "*/.git/*" | while read -r file; do
    echo "### 📂 File: \`$file\`" >> $OUTPUT_FILE
    echo '```' >> $OUTPUT_FILE
    cat "$file" >> $OUTPUT_FILE
    echo '```' >> $OUTPUT_FILE
    echo "" >> $OUTPUT_FILE
done
echo "✅ REPO_STATE.md généré avec succès !"
