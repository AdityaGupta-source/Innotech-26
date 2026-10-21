import asyncio
import base64
import json
from datetime import UTC, datetime
from types import SimpleNamespace
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient

from app.api.routes import analysis as analysis_routes
from app.api.routes import auth as auth_routes
from app.api.routes import authenticity as authenticity_routes
from app.core.security import get_current_user
from app.db.session import get_db
from app.integrations import gemini_authenticity
from app.main import app
from app.schemas.authenticity import SellerQuestion, UncertainItem, VerifiedItem
from app.services.auth import hash_password, verify_password


@pytest.fixture
def client() -> TestClient:
    async def fake_db():
        yield object()

    app.dependency_overrides[get_db] = fake_db
    yield TestClient(app)
    app.dependency_overrides.clear()


def test_password_hash_round_trip_supports_long_passwords() -> None:
    password = "a secure password with more than seventy-two bytes " * 3
    hashed = hash_password(password)

    assert verify_password(password, hashed)
    assert not verify_password("different password", hashed)


def test_media_builder_limits_attachments_to_supported_types() -> None:
    contents = gemini_authenticity._build_model_contents(
        "prompt",
        [
            ("image/jpeg", base64.b64encode(b"image-bytes").decode()),
            ("text/plain", base64.b64encode(b"ignore-me").decode()),
            ("image/png", "not-valid-base64"),
        ],
    )

    assert isinstance(contents, list)
    assert contents[0] == "prompt"
    assert contents[1]["mime_type"] == "image/jpeg"
    assert contents[1]["data"] == b"image-bytes"
    assert len(contents) == 2


def test_model_only_verified_result_is_downgraded(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    class FakeModel:
        async def generate_content_async(self, _prompt: str) -> SimpleNamespace:
            return SimpleNamespace(
                text=json.dumps(
                    {
                        "overall_status": "verified",
                        "ai_summary": "The label looks consistent.",
                        "verified_items": [{"claim": "Brand", "finding": "The name is visible."}],
                        "uncertain_items": [],
                        "next_steps": "Ask for official verification.",
                    }
                )
            )

    monkeypatch.setattr(gemini_authenticity, "_get_model", lambda: FakeModel())

    result = asyncio.run(
        gemini_authenticity.analyse_authenticity(
            product_name="Wireless headphones",
            product_category="Electronics",
            seller_claim="Authentic brand product",
            evidence_texts=["seller label"],
        )
    )

    assert result["overall_status"] == "unverified"
    assert result["verified_items"] == []
    assert result["uncertain_items"][0].claim == "Brand"


def _user() -> SimpleNamespace:
    return SimpleNamespace(
        user_id=uuid4(),
        email="traveler@example.com",
        password_hash="stored-hash",
        display_name="Traveler",
        is_active=True,
        created_at=datetime.now(UTC),
        last_login_at=None,
    )


def test_register_creates_account(client: TestClient, monkeypatch: pytest.MonkeyPatch) -> None:
    user = _user()

    async def no_existing(*_args, **_kwargs):
        return None

    async def create_user(*_args, **_kwargs):
        return user

    monkeypatch.setattr(auth_routes.user_repo, "get_user_by_email", no_existing)
    monkeypatch.setattr(auth_routes.user_repo, "create_user", create_user)
    monkeypatch.setattr(auth_routes, "hash_password", lambda _password: "hashed-password")

    response = client.post(
        "/api/v1/auth/register",
        json={
            "email": "traveler@example.com",
            "password": "safe password",
            "display_name": "Traveler",
        },
    )

    assert response.status_code == 201
    assert response.json()["user_id"] == str(user.user_id)
    assert response.json()["email"] == user.email


def test_login_returns_access_and_refresh_tokens(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    user = _user()

    async def find_user(*_args, **_kwargs):
        return user

    async def store_refresh(*_args, **_kwargs):
        return None

    async def update_login(*_args, **_kwargs):
        return None

    monkeypatch.setattr(auth_routes.user_repo, "get_user_by_email", find_user)
    monkeypatch.setattr(auth_routes.user_repo, "store_refresh_token", store_refresh)
    monkeypatch.setattr(auth_routes.user_repo, "update_last_login", update_login)
    monkeypatch.setattr(auth_routes, "verify_password", lambda _plain, _hashed: True)

    response = client.post(
        "/api/v1/auth/login",
        json={"email": "traveler@example.com", "password": "safe password"},
    )

    body = response.json()
    assert response.status_code == 200
    assert body["token_type"] == "bearer"
    assert body["access_token"]
    assert body["refresh_token"]
    assert body["expires_in"] == 900


def test_authenticity_session_requires_ownership(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    user = _user()

    async def current_user():
        return user

    async def no_session(*_args, **_kwargs):
        return None

    app.dependency_overrides[get_current_user] = current_user
    monkeypatch.setattr(authenticity_routes.authenticity_repo, "get_session", no_session)

    response = client.get(f"/api/v1/authenticity/sessions/{uuid4()}")

    assert response.status_code == 404
    assert response.json()["detail"] == "Session not found."


def test_authenticity_session_creation_returns_contract(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    user = _user()
    session = SimpleNamespace(
        session_id=uuid4(),
        product_name="Wireless headphones",
        product_category="Electronics",
        seller_claim="Brand-new authentic product",
        image_path=None,
        created_at=datetime.now(UTC),
    )

    async def current_user():
        return user

    async def create_session(*_args, **_kwargs):
        return session

    app.dependency_overrides[get_current_user] = current_user
    monkeypatch.setattr(authenticity_routes.authenticity_repo, "create_session", create_session)

    response = client.post(
        "/api/v1/authenticity/sessions",
        json={
            "product_name": "Wireless headphones",
            "product_category": "Electronics",
            "seller_claim": "Brand-new authentic product",
        },
    )

    assert response.status_code == 201
    assert response.json()["session_id"] == str(session.session_id)
    assert response.json()["product_name"] == session.product_name


def test_android_analysis_contract_maps_safe_result(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    async def fake_analysis(**_kwargs):
        return {
            "overall_status": "suspicious",
            "ai_summary": "The claim needs more evidence.",
            "verified_items": [VerifiedItem(claim="Brand", finding="The name is visible.")],
            "uncertain_items": [
                UncertainItem(claim="Origin", reason="No origin document was supplied.")
            ],
            "next_steps": "Ask for an official record.",
        }

    async def fake_questions(**_kwargs):
        return [
            SellerQuestion(
                question="Can you show the original invoice?",
                expected_answer="The invoice should identify the seller and product.",
                warning_signs="A refusal to provide any purchase record.",
                further_verification="Compare the serial number with the invoice.",
            )
        ]

    monkeypatch.setattr(analysis_routes, "analyse_authenticity", fake_analysis)
    monkeypatch.setattr(analysis_routes, "generate_seller_questions", fake_questions)

    response = client.post(
        "/api/v1/analyze",
        json={
            "productName": "Wireless headphones",
            "category": "Electronics",
            "sellerClaims": "Authentic brand product",
            "evidence": [],
        },
    )

    body = response.json()
    assert response.status_code == 200
    assert body["overallAssessment"] == "SUSPICIOUS"
    assert body["independentlyVerified"] is False
    assert body["trustedVerificationSource"] == ""
    assert body["questionsToAsk"][0]["question"] == "Can you show the original invoice?"


def test_evidence_endpoint_requires_authentication(client: TestClient) -> None:
    response = client.post(
        f"/api/v1/authenticity/sessions/{uuid4()}/evidence",
        json={"evidence_type": "unsupported"},
    )

    assert response.status_code == 401
