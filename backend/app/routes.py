from uuid import UUID

import anyio
from fastapi import (APIRouter, Depends, Header, HTTPException, WebSocket,
                     WebSocketDisconnect)
from sqlalchemy import select
from sqlalchemy.orm import Session

from . import debt, schemas, services
from .db import SessionLocal, get_db
from .models import ChangeLog, Group, GroupMember, User
from .realtime import manager

router = APIRouter()


def current_user(x_user_id: UUID = Header(...), db: Session = Depends(get_db)) -> User:
    user = db.get(User, x_user_id)
    if not user:
        raise HTTPException(401, "Unknown user")
    return user


def require_member(db: Session, group_id: UUID, user_id: UUID):
    if not db.get(GroupMember, (group_id, user_id)):
        raise HTTPException(403, "Not a member of this group")


def notify(group_id: UUID, msg: dict | None):
    if msg:  # called from a sync endpoint running in a worker thread
        anyio.from_thread.run(manager.broadcast, group_id, msg)


@router.post("/users", response_model=schemas.UserOut)
def create_user(body: schemas.UserCreate, db: Session = Depends(get_db)):
    email = body.email.strip().lower()
    user = db.scalar(select(User).where(User.email == email))
    if not user:                       # acts as simple "login or register"
        user = User(name=body.name, email=email)
        db.add(user)
        db.commit()
        db.refresh(user)
    return user


@router.post("/groups", response_model=schemas.GroupOut)
def create_group(body: schemas.GroupCreate, user: User = Depends(current_user),
                 db: Session = Depends(get_db)):
    g = Group(name=body.name, created_by=user.id)
    db.add(g)
    db.flush()
    db.add(GroupMember(group_id=g.id, user_id=user.id))
    db.commit()
    db.refresh(g)
    return g


@router.get("/groups", response_model=list[schemas.GroupOut])
def my_groups(user: User = Depends(current_user), db: Session = Depends(get_db)):
    return db.scalars(select(Group).join(GroupMember, GroupMember.group_id == Group.id)
                      .where(GroupMember.user_id == user.id)).all()


@router.get("/groups/{group_id}", response_model=schemas.GroupDetail)
def group_detail(group_id: UUID, user: User = Depends(current_user),
                 db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    g = db.get(Group, group_id)
    members = db.scalars(select(User).join(GroupMember, GroupMember.user_id == User.id)
                         .where(GroupMember.group_id == group_id)).all()
    return {"id": g.id, "name": g.name, "members": members}


@router.post("/groups/{group_id}/members", response_model=schemas.UserOut)
def add_member(group_id: UUID, body: schemas.MemberAdd, user: User = Depends(current_user),
               db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    u = db.scalar(select(User).where(User.email == body.email.strip().lower()))
    if not u:
        raise HTTPException(404, "No user with that email")
    if not db.get(GroupMember, (group_id, u.id)):
        db.add(GroupMember(group_id=group_id, user_id=u.id))
        db.commit()
    return u


@router.post("/groups/{group_id}/expenses", response_model=schemas.ExpenseOut, status_code=201)
def create_expense(group_id: UUID, body: schemas.ExpenseIn, user: User = Depends(current_user),
                   db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    e, msg = services.create_expense(db, group_id, body)
    payload = services.expense_payload(e)
    db.commit()
    notify(group_id, msg)
    return payload


@router.put("/groups/{group_id}/expenses/{expense_id}", response_model=schemas.ExpenseOut)
def update_expense(group_id: UUID, expense_id: UUID, body: schemas.ExpenseIn,
                   user: User = Depends(current_user), db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    e, msg = services.update_expense(db, group_id, expense_id, body)
    payload = services.expense_payload(e)
    db.commit()
    notify(group_id, msg)
    return payload


@router.delete("/groups/{group_id}/expenses/{expense_id}", response_model=schemas.ExpenseOut)
def delete_expense(group_id: UUID, expense_id: UUID, user: User = Depends(current_user),
                   db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    e, msg = services.delete_expense(db, group_id, expense_id)
    payload = services.expense_payload(e)
    db.commit()
    notify(group_id, msg)
    return payload


@router.get("/groups/{group_id}/expenses", response_model=list[schemas.ExpenseOut])
def list_expenses(group_id: UUID, user: User = Depends(current_user),
                  db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    from .models import Expense
    rows = db.scalars(select(Expense).where(Expense.group_id == group_id,
                                            Expense.deleted_at.is_(None))
                      .order_by(Expense.created_at.desc())).all()
    return [services.expense_payload(e) for e in rows]


@router.post("/groups/{group_id}/settlements", status_code=201)
def create_settlement(group_id: UUID, body: schemas.SettlementIn,
                      user: User = Depends(current_user), db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    s, msg = services.create_settlement(db, group_id, body)
    out = {"id": s.id, "from_user": s.from_user, "to_user": s.to_user,
           "amount_minor": s.amount_minor}
    db.commit()
    notify(group_id, msg)
    return out


@router.get("/groups/{group_id}/balances")
def balances(group_id: UUID, user: User = Depends(current_user), db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    net = services.compute_net(db, group_id)
    return [{"user_id": u, "net_minor": v} for u, v in net.items()]


@router.get("/groups/{group_id}/simplify")
def simplify(group_id: UUID, mode: str = "optimal", user: User = Depends(current_user),
             db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    net = services.compute_net(db, group_id)
    fn = debt.simplify_optimal if mode == "optimal" else debt.simplify_greedy
    return [{"from_user": d, "to_user": c, "amount_minor": a} for d, c, a in fn(net)]


@router.get("/groups/{group_id}/changes")
def changes(group_id: UUID, since: int = 0, limit: int = 200,
            user: User = Depends(current_user), db: Session = Depends(get_db)):
    require_member(db, group_id, user.id)
    rows = db.scalars(select(ChangeLog).where(ChangeLog.group_id == group_id,
                                              ChangeLog.seq > since)
                      .order_by(ChangeLog.seq).limit(limit)).all()
    return [services.change_dict(c) for c in rows]


@router.websocket("/groups/{group_id}/stream")
async def stream(ws: WebSocket, group_id: UUID, user_id: UUID, since: int = 0):
    db = SessionLocal()
    try:
        if not db.get(GroupMember, (group_id, user_id)):
            await ws.close(code=4403)
            return
        await manager.connect(group_id, ws)
        missed = db.scalars(select(ChangeLog).where(
            ChangeLog.group_id == group_id, ChangeLog.seq > since)
            .order_by(ChangeLog.seq)).all()
        for c in missed:
            await ws.send_json(services.change_dict(c))
        while True:
            await ws.receive_text()
    except WebSocketDisconnect:
        pass
    finally:
        manager.disconnect(group_id, ws)
        db.close()