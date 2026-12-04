# Splitly Backend

REST API for **Splitly**, a group expense-splitting app (think Splitwise). Built with **FastAPI** and **PostgreSQL**, and consumed by an Android client written in Kotlin and Jetpack Compose.

![Python](https://img.shields.io/badge/python-3.12-blue)
![FastAPI](https://img.shields.io/badge/FastAPI-0.115-009688)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-336791)

> **Live API docs:** `https://<your-deployed-url>/docs`
> **Android app repo:** `https://github.com/<your-username>/splitly-android`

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
git clone https://github.com/<your-username>/splitly-backend.git
cd splitly-backend
cp .env.example .env
docker compose up --build
```

The API runs at `http://localhost:8000` and the interactive docs at `http://localhost:8000/docs`.

### Option 2: Run locally

```bash
git clone https://github.com/<your-username>/splitly-backend.git
cd splitly-backend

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
  -H "Authorization: Bearer
