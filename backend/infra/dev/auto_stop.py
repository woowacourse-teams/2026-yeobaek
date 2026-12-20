#!/usr/bin/env python3
"""Stop only this development EC2 instance when its manual reservation expires."""
import json
import re
import subprocess
import time
from datetime import datetime
from urllib.request import build_opener, ProxyHandler, Request

METADATA = "http://169.254.169.254/latest/"


def instance_id():
    client = build_opener(ProxyHandler({}))
    token = Request(METADATA + "api/token", method="PUT",
                    headers={"X-aws-ec2-metadata-token-ttl-seconds": "60"})
    with client.open(token, timeout=3) as response:
        value = response.read().decode()
    request = Request(METADATA + "meta-data/instance-id", headers={"X-aws-ec2-metadata-token": value})
    with client.open(request, timeout=3) as response:
        return response.read().decode()


def aws(action, instance):
    return json.loads(subprocess.check_output(
        ["aws", "ec2", action, "--region", "ap-northeast-2", "--instance-ids", instance,
         "--output", "json", "--no-cli-pager"], timeout=15))


def expired(instance, now):
    data = aws("describe-instances", instance)["Reservations"][0]["Instances"][0]
    if data["InstanceId"] != instance or data["State"]["Name"] != "running":
        return None
    tags = {tag["Key"]: tag["Value"] for tag in data.get("Tags", [])}
    value = tags.get("YeobaekAutoStop", "")
    if tags.get("Environment") != "dev" or not re.fullmatch(r"[0-9]{13}:[0-9]{10}", value):
        return None
    reserved_launch, deadline = map(int, value.split(":"))
    launch = datetime.fromisoformat(data["LaunchTime"].replace("Z", "+00:00"))
    launch_ms = round(launch.timestamp() * 1000)
    # Match DevEc2Reservation.current. Ignore the tag left by an earlier stop/start.
    if reserved_launch == launch_ms and launch.timestamp() < deadline <= now:
        return value
    return None


def main():
    instance = instance_id()
    value = expired(instance, time.time())
    if value:
        # Recheck after a short delay for an extension made near the deadline.
        time.sleep(10)
        if expired(instance, time.time()) == value:
            aws("stop-instances", instance)
            print("Requested stop for expired development reservation", flush=True)


if __name__ == "__main__":
    main()
