# Splitly Backend

REST API for **Splitly**, a group expense-splitting app (think Splitwise). Built with **FastAPI** and **PostgreSQL**, and consumed by an Android client written in Kotlin and Jetpack Compose.

![Python](https://img.shields.io/badge/python-3.12-blue)
![FastAPI](https://img.shields.io/badge/FastAPI-0.115-009688)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-336791)

---

## Features

- **Authentication:** signup and login with JWT access and refresh tokens; passwords hashed with bcrypt
- **Groups:** create groups, add and remove members, with membership-based authorization
- **Expenses:** add, edit and delete expenses with equal or custom splits
- **Balances:** per-member net balance computed from expenses, splits and settlements (the source of truth, never a stored column)
- **Debt simplification:** reduces many-way debts into the minimum number of payments
- **Settlements:** record "A paid B" payments
- **Money-safe:** all amounts stored as integer cents; splits always sum exactly to the total
- **Pagination, filtering and sorting** on list endpoints
- **Consistent error format** across all endpoints

## Tech Stack

| Area | Tools |
|---|---|
| Framework | FastAPI, Pydantic v2 |
| Database | PostgreSQL 16, SQLAlchemy 2.0, Alembic |
| Auth | JWT, passlib/bcrypt |
| Testing | pytest, httpx |
| DevOps | Docker, docker-compose, GitHub Actions |

## Project Structure

```
splitly-backend/
├── app/
│   ├── main.py              # FastAPI app and router registration
│   ├── core/                # config, security, exceptions
│   ├── db/                  # engine, session, Base
│   ├── models/              # SQLAlchemy models
│   ├── schemas/             # Pydantic request/response models
│   ├── api/v1/              # routers (auth, users, groups, expenses, balances)
│   └── services/            # business logic (splits, balances, debt simplification)
├── migrations/              # Alembic migrations
├── tests/
├── Dockerfile
├── docker-compose.yml
├── alembic.ini
├── requirements.txt
└── .env.example
```

## Getting Started

### Prerequisites

- Python 3.12+
- Docker and Docker Compose (recommended)
- Git

### Option 1: Docker (recommended)

```bash
git clone https://github.com/Krish8290/splitly_backend.git
cd splitly_backend
cp .env.example .env
docker compose up --build
```

The API runs at `http://localhost:8000` and the interactive docs at `http://localhost:8000/docs`.

### Option 2: Run locally

```bash
git clone https://github.com/Krish8290/splitly_backend.git
cd splitly_backend

python -m venv venv
source venv/bin/activate        # Windows: venv\Scripts\activate
pip install -r requirements.txt

cp .env.example .env            # then edit DATABASE_URL and SECRET_KEY

# start Postgres (or use your own instance)
docker run --name splitdb -e POSTGRES_PASSWORD=secret -e POSTGRES_DB=split \
  -p 5432:5432 -d postgres:16

alembic upgrade head
uvicorn app.main:app --reload
```

### Environment Variables

| Variable | Description | Example |
|---|---|---|
| `DATABASE_URL` | PostgreSQL connection string | `postgresql+psycopg://postgres:secret@localhost:5432/split` |
| `SECRET_KEY` | Key used to sign JWTs (generate a long random value) | `openssl rand -hex 32` |
| `ACCESS_TOKEN_EXPIRE_MINUTES` | Access token lifetime | `15` |
| `REFRESH_TOKEN_EXPIRE_DAYS` | Refresh token lifetime | `7` |
| `CORS_ORIGINS` | Allowed origins, comma separated | `http://localhost:3000` |

Never commit your real `.env` file.

## API Overview

Base path: `/api/v1`. Full interactive documentation is available at `/docs` (Swagger UI) and `/redoc`.

| Area | Method | Endpoint | Description |
|---|---|---|---|
| Auth | POST | `/auth/register` | Create an account |
| | POST | `/auth/login` | Get access and refresh tokens |
| | POST | `/auth/refresh` | Get a new access token |
| Users | GET | `/users/me` | Current user profile |
| | PATCH | `/users/me` | Update profile |
| Groups | POST | `/groups` | Create a group |
| | GET | `/groups` | List my groups |
| | GET | `/groups/{group_id}` | Group details |
| | POST | `/groups/{group_id}/members` | Add a member |
| | DELETE | `/groups/{group_id}/members/{user_id}` | Remove a member |
| Expenses | POST | `/groups/{group_id}/expenses` | Add an expense with splits |
| | GET | `/groups/{group_id}/expenses` | List expenses (`limit`, `offset`, `sort`) |
| | GET | `/groups/{group_id}/expenses/{expense_id}` | Expense details |
| | PATCH | `/groups/{group_id}/expenses/{expense_id}` | Update an expense |
| | DELETE | `/groups/{group_id}/expenses/{expense_id}` | Delete an expense |
| Balances | GET | `/groups/{group_id}/balances` | Net balance per member |
| | GET | `/groups/{group_id}/simplified-debts` | Minimum payments to settle up |
| | POST | `/groups/{group_id}/settlements` | Record a payment |

### Example request

```bash
curl -X POST http://localhost:8000/api/v1/groups/1/expenses \
  -H "Authorization: Bearer <access_token>" \
  -H "Content-Type: application/json" \
  -d '{
        "description": "Dinner",
        "amount_cents": 90000,
        "paid_by": 1,
        "split_between": [1, 2, 3]
      }'
```

### Error format

```json
{
  "error": {
    "code": "EXPENSE_NOT_FOUND",
    "message": "Expense 42 does not exist in this group"
  }
}
```

## Design Notes

**Money as integer cents.** Floats cause rounding errors, so amounts are stored as `BIGINT` cents. Equal splits distribute the remainder so shares always add up exactly (for example, 1000 split three ways is 334 + 333 + 333).

**Balances are derived, not stored.**

```
net = paid - owed_shares + settlements_sent - settlements_received
```

A positive net means others owe that member; a negative net means they owe others. The nets in a group always sum to zero, which is covered by a test.

**Debt simplification.** Members are split into creditors and debtors, and the largest debtor repeatedly pays the largest creditor until everything is settled. This greatly reduces the number of transactions compared with settling each expense individually.

**Transactions.** Creating an expense and its splits happens in a single database transaction, so either everything is saved or nothing is.

**Performance.** Foreign keys used in filters and joins are indexed, and list endpoints use eager loading (`selectinload` / `joinedload`) to avoid N+1 queries.

## Database Migrations

```bash
alembic revision --autogenerate -m "describe your change"   # create a migration
alembic upgrade head                                        # apply
alembic downgrade -1                                        # roll back one step
```

Always review the generated migration file before applying it.

## Testing

```bash
pytest -v
pytest --cov=app          # with coverage
```

Tests run against a separate test database. Key areas covered:

- Equal and custom split calculation
- Balance calculation (net balances sum to zero)
- Debt simplification
- Auth flow and permission checks (only members can access a group)

## Deployment

The app is containerized and deployed on **<Render>**.

```bash
docker build -t splitly-backend .
docker run -p 8000:8000 --env-file .env splitly-backend
```

## Roadmap

- [x] JWT authentication
- [x] Groups, expenses and splits
- [x] Balances and debt simplification
- [ ] Push notifications via FCM
- [ ] WebSocket live balance updates
- [ ] Receipt image upload
- [ ] CSV / PDF export
- [ ] Redis caching and rate limiting
- [ ] Idempotency keys for safe request retries


## Author

**<Your Name>**
GitHub: [@Krish8290](https://github.com/Krish8290) 
