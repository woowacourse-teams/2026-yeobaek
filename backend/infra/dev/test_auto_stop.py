import unittest
from unittest.mock import patch

import auto_stop


class AutoStopTest(unittest.TestCase):
    def setUp(self):
        self.instance = "i-0123456789abcdef0"
        self.value = "1700000000000:1700001800"
        self.data = {
            "InstanceId": self.instance, "LaunchTime": "2023-11-14T22:13:20Z", "State": {"Name": "running"},
            "Tags": [{"Key": "Environment", "Value": "dev"}, {"Key": "YeobaekAutoStop", "Value": self.value}]
        }
        self.response = {"Reservations": [{"Instances": [self.data]}]}

    def check(self, now):
        with patch.object(auto_stop, "aws", return_value=self.response):
            return auto_stop.expired(self.instance, now)

    def test_deadline(self):
        self.assertIsNone(self.check(1700001799))
        self.assertEqual(self.check(1700001800), self.value)

    def test_different_boot(self):
        for launch in ["2023-11-14T22:00:00Z", "2023-11-14T23:00:00Z"]:
            self.data["LaunchTime"] = launch
            self.assertIsNone(self.check(1700010000))

    def test_only_tagged_dev(self):
        self.data["Tags"][0]["Value"] = "prod"
        self.assertIsNone(self.check(1700010000))
        self.data["Tags"] = []
        self.assertIsNone(self.check(1700010000))

    def run_timer(self, second):
        with patch.object(auto_stop, "instance_id", return_value=self.instance), \
                patch.object(auto_stop, "expired", side_effect=[self.value, second]), \
                patch.object(auto_stop.time, "sleep"), patch.object(auto_stop, "aws") as aws:
            auto_stop.main()
            return aws

    def test_extension_or_cancel_during_recheck(self):
        self.run_timer(None).assert_not_called()
        self.run_timer("1700000000000:1700005400").assert_not_called()

    def test_stop_only_self(self):
        self.run_timer(self.value).assert_called_once_with("stop-instances", self.instance)
