import hashlib
import hmac
import os
import random
import string

BACKUP_KEY = os.environ["NOTES_BACKUP_KEY"].encode()
ALPHABET = string.ascii_letters + string.digits


def share_code():
    return "".join(random.choices(ALPHABET, k=12))


def sign(blob):
    return hmac.new(BACKUP_KEY, blob, hashlib.sha256).hexdigest()
