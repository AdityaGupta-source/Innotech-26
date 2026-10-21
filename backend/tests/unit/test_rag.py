"""
Unit tests for RAG knowledge base retrieval and authenticity chat routes.
"""

from unittest.mock import AsyncMock, MagicMock, patch
import pytest
from httpx import ASGITransport, AsyncClient

from app.main import app
from app.rag.knowledge_base import retrieve_standards_for_product


def test_rag_retrieval_pashmina():
    std = retrieve_standards_for_product("Kashmiri Pashmina Shawl", category="textiles", seller_claim="Pure Cashmere 100%")
    assert std.domain_id == "pashmina_kashmir"
    assert std.is_certificate_mandatory is True
    assert "GI" in std.mandated_mark_or_certificate
    assert "IICT" in std.official_body
    assert len(std.seller_interrogation_questions) >= 2


def test_rag_retrieval_gold():
    std = retrieve_standards_for_product("Gold Bangle 22K", category="jewellery", seller_claim="Pure gold")
    assert std.domain_id == "gold_silver_jewellery"
    assert std.is_certificate_mandatory is True
    assert "HUID" in std.mandated_mark_or_certificate
    assert "BIS" in std.official_body


def test_rag_retrieval_saffron():
    std = retrieve_standards_for_product("Kashmiri Kesar", category="spices", seller_claim="Original saffron")
    assert std.domain_id == "saffron_spices"
    assert std.is_certificate_mandatory is True
    assert "IIKSTC" in std.official_body or "GI" in std.mandated_mark_or_certificate


def test_rag_retrieval_handicrafts_non_mandatory():
    std = retrieve_standards_for_product("Wooden Walnut Box", category="handicrafts", seller_claim="Handmade")
    assert std.domain_id == "handicrafts_general"
    assert std.is_certificate_mandatory is False  # Prevents fake certificate scam!


@pytest.mark.asyncio
async def test_start_chat_endpoint_fallback():
    """Verify start chat produces grounded responses even if AI key is mocked or unavailable."""
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as client:
        response = await client.post(
            "/api/v1/authenticity/chat/start",
            json={
                "product_name": "Kashmiri Pashmina Shawl",
                "seller_claims": "100% pure pashmina, GI certified",
            },
        )
        assert response.status_code == 200
        data = response.json()
        assert "session_id" in data
        assert "reply_text" in data
        assert "stage" in data
        assert data["stage"]["governing_body"] != ""
        assert len(data["stage"]["suggested_seller_questions"]) > 0
