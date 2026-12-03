"""Lightweight Wi-Fi OTA update server for Dynamic Island APK."""
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import os
import re
import socket

PORT = 8765
BASE_DIR = os.path.dirname(os.path.abspath(__file__))
APK_PATH = os.path.join(BASE_DIR, "app", "build", "outputs", "apk", "debug", "app-debug.apk")
GRADLE_PATH = os.path.join(BASE_DIR, "app", "build.gradle.kts")


def read_version_info():
    version_code = 1
    version_name = "1.0"
    if os.path.exists(GRADLE_PATH):
        with open(GRADLE_PATH, "r", encoding="utf-8") as f:
            content = f.read()
        m_code = re.search(r"versionCode\s*=\s*(\d+)", content)
        m_name = re.search(r'versionName\s*=\s*"([^"]+)"', content)
        if m_code:
            version_code = int(m_code.group(1))
        if m_name:
            version_name = m_name.group(1)
    return version_code, version_name


def get_local_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


class OtaHandler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path == "/version.json":
            code, name = read_version_info()
            payload = json.dumps({
                "versionCode": code,
                "versionName": name,
                "apkExists": os.path.exists(APK_PATH),
                "notes": "Latest Wi-Fi build"
            }).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)
        elif self.path == "/app-debug.apk":
            if not os.path.exists(APK_PATH):
                self.send_error(404, "APK not built yet")
                return
            size = os.path.getsize(APK_PATH)
            self.send_response(200)
            self.send_header("Content-Type", "application/vnd.android.package-archive")
            self.send_header("Content-Length", str(size))
            self.end_headers()
            with open(APK_PATH, "rb") as f:
                while True:
                    chunk = f.read(64 * 1024)
                    if not chunk:
                        break
                    self.wfile.write(chunk)
        else:
            self.send_error(404, "Not Found")

    def log_message(self, format, *args):
        print(f"[OTA] {self.address_string()} - {format % args}")


if __name__ == "__main__":
    code, name = read_version_info()
    ip = get_local_ip()
    print(f"Dynamic Island Wi-Fi OTA Server running on http://{ip}:{PORT}")
    print(f"Serving v{name} (build {code}) -> {APK_PATH}")
    HTTPServer(("0.0.0.0", PORT), OtaHandler).serve_forever()
