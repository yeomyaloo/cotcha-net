import os
import re
import subprocess
import tempfile

from markupsafe import escape

PDF_DIR = os.environ.get("NOTES_PDF_DIR", "/var/lib/notes/pdf")


def note_html(note):
    return f"<h1>{escape(note['title'])}</h1><div>{escape(note['body'])}</div>"


def pdf_name(title):
    return re.sub(r"[\s/\\]+", "_", title) + ".pdf"


def to_pdf(title, html):
    with tempfile.NamedTemporaryFile("w", suffix=".html", delete=False) as src:
        src.write(html)
    out = os.path.join(PDF_DIR, pdf_name(title))
    subprocess.run(f"wkhtmltopdf {src.name} '{out}'", shell=True, check=True)
    return out
