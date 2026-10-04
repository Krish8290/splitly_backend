def split_equal(amount_minor: int, user_ids: list) -> dict:
    ids = sorted(user_ids, key=str)
    base, rem = divmod(amount_minor, len(ids))
    return {uid: base + (1 if i < rem else 0) for i, uid in enumerate(ids)}