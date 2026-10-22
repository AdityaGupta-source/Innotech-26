"""add refresh token user foreign key

Revision ID: 1f6f6a0b4c3d
Revises: 0b0606f87d47
Create Date: 2026-10-21

"""
from collections.abc import Sequence

from alembic import op


revision: str = "1f6f6a0b4c3d"
down_revision: str | None = "0b0606f87d47"
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    op.create_foreign_key(
        "fk_refresh_tokens_user_id_users",
        "refresh_tokens",
        "users",
        ["user_id"],
        ["user_id"],
        ondelete="CASCADE",
    )


def downgrade() -> None:
    op.drop_constraint(
        "fk_refresh_tokens_user_id_users",
        "refresh_tokens",
        type_="foreignkey",
    )
