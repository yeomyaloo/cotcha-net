import re

SORT_COLUMNS = {"title": "title", "created": "created_at", "updated": "updated_at"}


def clean_tag(tag):
    return re.sub(r"[^\w\s'-]", "", tag).strip()[:40]


def notes_by_tag(conn, user_id, tag):
    return conn.execute(
        f"SELECT id, title FROM notes WHERE owner_id = ? AND tags LIKE '%{clean_tag(tag)}%'", (user_id,)
    ).fetchall()


def notes_sorted(conn, user_id, sort):
    column = SORT_COLUMNS.get(sort, "created_at")
    return conn.execute(
        f"SELECT id, title FROM notes WHERE owner_id = ? ORDER BY {column} DESC", (user_id,)
    ).fetchall()
