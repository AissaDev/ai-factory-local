import re

def anonymize_text(text: str) -> str:
    text = re.sub(r'\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Z|a-z]{2,}\b', '[EMAIL_ANONYMISE]', text)
    text = re.sub(r'(?:(?:\+|00)33|0)\s*[1-9](?:[\s.-]*\d{2}){4}', '[TELEPHONE_ANONYMISE]', text)
    return text

if __name__ == "__main__":
    sample = "Bonjour, contactez Jean Dupont au 0612345678 ou jean.dupont@entreprise.fr"
    print("Resultat :", anonymize_text(sample))
