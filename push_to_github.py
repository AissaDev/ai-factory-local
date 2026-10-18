import subprocess
import sys

if sys.platform == "win32":
    sys.stdout.reconfigure(encoding='utf-8')

def run_git_workflow():
    steps = [
        ["git", "init"],
        ["git", "checkout", "-B", "feature/ai-factory-local-v1"],
        ["git", "add", "."],
        ["git", "commit", "-m", "feat: complete industrial local AI factory with Spring Boot, React, and Python engine"],
    ]

    print("[+] Lancement du workflow Git local...")
    for cmd in steps:
        print(f"\n> Exécution : {' '.join(cmd)}")
        res = subprocess.run(cmd, capture_output=True, text=True)
        print(res.stdout if res.stdout else res.stderr)

    print("\n[INFO] Pour pousser vers ton dépôt distant GitHub, assure-toi d'avoir configuré ton remote :")
    print("       git remote add origin https://github.com/AissaDev/ai-factory-local.git")
    print("       git push -u origin feature/ai-factory-local-v1")

if __name__ == "__main__":
    run_git_workflow()