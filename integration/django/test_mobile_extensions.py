import io
import json
import os
from unittest.mock import patch

from django.contrib.auth import get_user_model
from django.core.cache import cache
from django.test import TestCase
from rest_framework.test import APIClient

from clientes.models import Customer
from control360_assistant import _gemini_answer
from control360_push import _device_key
from pedidos.models import Order
from productos.models import Category, Product


class MobileExtensionsTest(TestCase):
    assistant = "/api/v1/mobile/assistant/"
    device = "/api/v1/mobile/device/"

    def setUp(self):
        cache.clear()
        users = get_user_model().objects
        self.seller = users.create_user(username="fixture-seller", role="seller")
        self.other = users.create_user(username="fixture-other", role="seller")
        customer = Customer.objects.create(name="Cliente confidencial", document="TEST-DOC")
        self.visible = Order.objects.create(customer=customer, seller=self.seller, total=42)
        self.hidden = Order.objects.create(customer=customer, seller=self.other, total=24)
        category = Category.objects.create(name="Prueba")
        self.alert = Product.objects.create(
            sku="SKU-REPOSICION", name="Producto de prueba", price=4, stock=1, minimum_stock=3, category=category,
        )
        self.client = APIClient()

    def assistant_input(self):
        return {
            "question": "Resume las alertas",
            "focus": {
                "scope": "warehouse",
                "order_ids": [self.visible.pk, self.hidden.pk],
                "product_ids": [self.alert.pk],
            },
        }

    def test_requires_authentication_and_explicit_provider_configuration(self):
        response = self.client.post(self.assistant, self.assistant_input(), format="json", secure=True)
        self.assertEqual(response.status_code, 401)
        self.client.force_authenticate(self.seller)
        with patch.dict(os.environ, {"CONTROL360_GEMINI_KEY": ""}):
            response = self.client.post(self.assistant, self.assistant_input(), format="json", secure=True)
        self.assertEqual(response.status_code, 424)

    def test_status_requires_session_and_keeps_the_key_private(self):
        self.assertEqual(self.client.get(self.assistant, secure=True).status_code, 401)
        self.client.force_authenticate(self.seller)
        with patch.dict(os.environ, {"CONTROL360_GEMINI_KEY": ""}):
            self.assertFalse(self.client.get(self.assistant, secure=True).data["configured"])
        with patch.dict(os.environ, {"CONTROL360_GEMINI_KEY": "test-provider-key"}):
            response = self.client.get(self.assistant, secure=True)
        self.assertEqual(response.data, {"configured": True, "detail": None})
        self.assertNotContains(response, "test-provider-key")

    def test_restricts_context_to_the_account_and_excludes_customer_identity(self):
        self.client.force_authenticate(self.seller)
        with (
            patch.dict(os.environ, {"CONTROL360_GEMINI_KEY": "fixture", "CONTROL360_GEMINI_MODEL": "gemini-2.5-flash"}),
            patch("control360_assistant._gemini_answer", return_value="Respuesta del servicio de prueba") as provider,
        ):
            result = self.client.post(self.assistant, self.assistant_input(), format="json", secure=True)
        self.assertEqual(result.status_code, 200)
        self.assertEqual(result.data["answer"], "Respuesta del servicio de prueba")
        context = provider.call_args.args[2]
        codes = [item["codigo"] for item in context["pedidos"]["pedidos_enfocados"]]
        self.assertEqual(codes, [f"PED-{self.visible.pk:04d}"])
        self.assertIn("SKU-REPOSICION", str(context))
        self.assertNotIn("Cliente confidencial", str(context))
        self.assertNotIn("TEST-DOC", str(context))

    def test_inventory_question_sends_only_replenishment_context(self):
        Product.objects.create(
            sku="SKU-INACTIVO", name="Producto inactivo", price=4, stock=0, minimum_stock=3,
            category=self.alert.category, is_active=False,
        )
        Product.objects.create(
            sku="SKU-SUFICIENTE", name="Producto con existencias", price=4, stock=5, minimum_stock=3,
            category=self.alert.category,
        )
        self.client.force_authenticate(self.seller)
        question = "¿Qué productos tienen poco stock y necesitan reposición?"
        with (
            patch.dict(os.environ, {"CONTROL360_GEMINI_KEY": "fixture", "CONTROL360_GEMINI_MODEL": "gemini-2.5-flash"}),
            patch("control360_assistant._gemini_answer", return_value="Respuesta de prueba") as provider,
        ):
            response = self.client.post(
                self.assistant, {"question": question, "focus": {"scope": "inventory"}},
                format="json", secure=True,
            )
        self.assertEqual(response.status_code, 200)
        context = provider.call_args.args[2]
        self.assertEqual(context["pregunta"], question)
        self.assertNotIn("pedidos", context)
        self.assertEqual(context["inventario"]["total_stock_bajo"], 1)
        self.assertEqual(context["inventario"]["reposicion_por_existencia"], [{
            "sku": self.alert.sku, "name": self.alert.name, "stock": 1, "minimum_stock": 3,
        }])

    def test_parses_the_provider_response_and_keeps_the_key_in_the_header(self):
        response = {"candidates": [{"content": {"parts": [
            {"text": "internal", "thought": True}, {"text": "Repón el SKU de prueba."},
        ]}}]}
        with patch("control360_assistant._provider.open", return_value=io.BytesIO(json.dumps(response).encode())) as call:
            answer = _gemini_answer("gemini-2.5-flash", "fixture-key", {"pregunta": "¿Reponer?"})
        request = call.call_args.args[0]
        self.assertEqual(answer, "Repón el SKU de prueba.")
        self.assertEqual(request.host, "generativelanguage.googleapis.com")
        self.assertEqual(request.get_header("X-goog-api-key"), "fixture-key")
        self.assertNotIn("fixture-key", request.full_url)
        self.assertNotIn(b"fixture-key", request.data)

    def test_fcm_device_registration_is_scoped_and_can_be_revoked(self):
        token = "fixture:" + "x" * 42
        payload = {"enabled": True, "token": token}
        self.assertEqual(self.client.post(self.device, payload, format="json", secure=True).status_code, 401)
        self.client.force_authenticate(self.seller)
        self.assertEqual(self.client.post(self.device, payload, format="json", secure=True).status_code, 204)
        self.assertEqual(cache.get(_device_key(self.seller.pk)), token)
        self.assertIsNone(cache.get(_device_key(self.other.pk)))
        payload["enabled"] = False
        self.assertEqual(self.client.post(self.device, payload, format="json", secure=True).status_code, 204)
        self.assertIsNone(cache.get(_device_key(self.seller.pk)))
