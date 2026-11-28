"""Optional device registration and data-only FCM wake-up for the Django backend."""
from django.core.cache import cache
from rest_framework import serializers
from rest_framework.decorators import api_view, parser_classes, throttle_classes
from rest_framework.parsers import JSONParser
from rest_framework.response import Response
from rest_framework.throttling import UserRateThrottle

MAX_AGE = 14 * 24 * 60 * 60


class DeviceThrottle(UserRateThrottle):
    scope = "control360_device"
    rate = "12/min"


class Device(serializers.Serializer):
    token = serializers.RegexField(r"\A[A-Za-z0-9_:-]{30,4096}\Z", max_length=4096)
    enabled = serializers.BooleanField()


def _device_key(user_id):
    return f"control360:push:user:{user_id}"


@api_view(["POST"])
@parser_classes([JSONParser])
@throttle_classes([DeviceThrottle])
def device(request):
    """Register one app installation per account using the existing Django session."""
    serializer = Device(data=request.data)
    serializer.is_valid(raise_exception=True)
    data = serializer.validated_data
    key = _device_key(request.user.pk)
    if data["enabled"]:
        cache.set(key, data["token"], timeout=MAX_AGE)
    elif cache.get(key) == data["token"]:
        cache.delete(key)
    return Response(status=204)


def send_sync(user_id):
    """Queue from an authenticated backend event. The message includes no record data."""
    import firebase_admin
    from firebase_admin import messaging

    token = cache.get(_device_key(user_id))
    if not token:
        return False
    try:
        firebase_admin.get_app()
    except ValueError:
        firebase_admin.initialize_app()
    try:
        messaging.send(messaging.Message(data={"type": "control360_sync"}, token=token))
    except messaging.UnregisteredError:
        if cache.get(_device_key(user_id)) == token:
            cache.delete(_device_key(user_id))
        return False
    return True
