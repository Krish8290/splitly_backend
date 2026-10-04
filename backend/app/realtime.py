from collections import defaultdict
from uuid import UUID
from fastapi import WebSocket


class ConnectionManager:
    def __init__(self):
        self.rooms: dict[UUID, set[WebSocket]] = defaultdict(set)

    async def connect(self, group_id: UUID, ws: WebSocket):
        await ws.accept()
        self.rooms[group_id].add(ws)

    def disconnect(self, group_id: UUID, ws: WebSocket):
        self.rooms[group_id].discard(ws)

    async def broadcast(self, group_id: UUID, message: dict):
        for ws in list(self.rooms[group_id]):
            try:
                await ws.send_json(message)
            except Exception:
                self.disconnect(group_id, ws)


manager = ConnectionManager()