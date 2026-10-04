from collections import defaultdict
from datetime import datetime, timezone
from uuid import UUID

from fastapi import HTTPException
from sqlalchemy import select, text
from sqlalchemy.orm import Session

from .models import (ChangeLog, Expense, ExpenseSplit, GroupMember, Settlement)
from .money import split_equal


def lock_group(db: Session, group_id: UUID):
    db.execute(text("SELECT pg_advisory_xact_lock(hashtext(:g))"), {"g": str(group_id)})


def change_dict(c: ChangeLog) -> dict:
    return {"seq": c.seq, "entity": c.entity, "entity_id": c.entity_id, "payload": c.payload}


def record_change(db: Session, group_id, entity, entity_id, payload) -> dict:
    c = ChangeLog(group_id=group_id, entity=entity, entity_id=str(entity_id), payload=payload)
    db.add(c)
    db.flush()
    return change_dict(c)


def expense_payload(e: Expense) -> dict:
    return {
        "id": str(e.id), "group_id": str(e.group_id), "payer_id": str(e.payer_id),
        "amount_minor": e.amount_minor, "currency": e.currency,
        "description": e.description, "version": e.version,
        "deleted": e.deleted_at is not None,
        "created_ms": int(e.created_at.timestamp() * 1000),
        "splits": [{"user_id": str(s.user_id), "share_minor": s.share_minor} for s in e.splits],
    }


def resolve_splits(db: Session, group_id, data) -> dict:
    members = set(db.scalars(select(GroupMember.user_id).where(GroupMember.group_id == group_id)))
    if data.payer_id not in members:
        raise HTTPException(422, "Payer is not a group member")
    if data.splits is not None:
        shares = {}
        for s in data.splits:
            if s.user_id in shares:
                raise HTTPException(422, "Duplicate user in splits")
            shares[s.user_id] = s.share_minor
        if sum(shares.values()) != data.amount_minor:
            raise HTTPException(422, "Splits must add up to the amount")
    else:
        if len(set(data.split_among)) != len(data.split_among):
            raise HTTPException(422, "Duplicate user in split_among")
        shares = split_equal(data.amount_minor, data.split_among)
    if not set(shares) <= members:
        raise HTTPException(422, "Split includes a non-member")
    return shares


def _get_expense(db, group_id, expense_id) -> Expense:
    e = db.get(Expense, expense_id)
    if not e or e.group_id != group_id:
        raise HTTPException(404, "Expense not found")
    return e


def create_expense(db: Session, group_id, data):
    lock_group(db, group_id)
    existing = db.get(Expense, data.id)
    if existing:                                  # idempotent retry
        if existing.group_id != group_id:
            raise HTTPException(409, "Expense id belongs to another group")
        return existing, None
    shares = resolve_splits(db, group_id, data)
    e = Expense(id=data.id, group_id=group_id, payer_id=data.payer_id,
                amount_minor=data.amount_minor, currency=data.currency,
                description=data.description, version=1)
    e.splits = [ExpenseSplit(user_id=u, share_minor=v) for u, v in shares.items()]
    db.add(e)
    db.flush()
    return e, record_change(db, group_id, "expense", e.id, expense_payload(e))


def update_expense(db: Session, group_id, expense_id, data):
    lock_group(db, group_id)
    e = _get_expense(db, group_id, expense_id)
    if e.deleted_at:
        raise HTTPException(409, "Expense was deleted")
    if data.base_version is not None and data.base_version != e.version:
        raise HTTPException(409, f"Version conflict: server is at {e.version}")
    shares = resolve_splits(db, group_id, data)
    e.payer_id, e.amount_minor = data.payer_id, data.amount_minor
    e.currency, e.description = data.currency, data.description
    e.splits.clear()
    db.flush()
    e.splits.extend(ExpenseSplit(user_id=u, share_minor=v) for u, v in shares.items())
    e.version += 1
    db.flush()
    return e, record_change(db, group_id, "expense", e.id, expense_payload(e))


def delete_expense(db: Session, group_id, expense_id):
    lock_group(db, group_id)
    e = _get_expense(db, group_id, expense_id)
    if e.deleted_at:
        return e, None
    e.deleted_at = datetime.now(timezone.utc)
    e.version += 1
    db.flush()
    return e, record_change(db, group_id, "expense", e.id, expense_payload(e))


def create_settlement(db: Session, group_id, data):
    lock_group(db, group_id)
    existing = db.get(Settlement, data.id)
    if existing:
        return existing, None
    members = set(db.scalars(select(GroupMember.user_id).where(GroupMember.group_id == group_id)))
    if data.from_user == data.to_user or not {data.from_user, data.to_user} <= members:
        raise HTTPException(422, "Invalid settlement parties")
    s = Settlement(id=data.id, group_id=group_id, from_user=data.from_user,
                   to_user=data.to_user, amount_minor=data.amount_minor)
    db.add(s)
    db.flush()
    payload = {"id": str(s.id), "from_user": str(s.from_user), "to_user": str(s.to_user),
               "amount_minor": s.amount_minor}
    return s, record_change(db, group_id, "settlement", s.id, payload)


def compute_net(db: Session, group_id) -> dict:
    net = defaultdict(int)
    for uid in db.scalars(select(GroupMember.user_id).where(GroupMember.group_id == group_id)):
        net[uid] += 0
    expenses = db.scalars(select(Expense).where(
        Expense.group_id == group_id, Expense.deleted_at.is_(None))).all()
    for e in expenses:
        net[e.payer_id] += e.amount_minor
        for s in e.splits:
            net[s.user_id] -= s.share_minor
    for s in db.scalars(select(Settlement).where(Settlement.group_id == group_id)):
        net[s.from_user] += s.amount_minor   # they paid someone back
        net[s.to_user] -= s.amount_minor
    return dict(net)