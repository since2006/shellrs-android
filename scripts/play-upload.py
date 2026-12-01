#!/usr/bin/env python3
"""Puts a release's bundle on a Google Play track, with its notes, for the
release workflow (.github/workflows/release.yml):

  scripts/play-upload.py <package> <bundle.aab> <track> <version> \\
      --notes notes.md [--notes-zh notes.zh.md] [--mapping mapping.txt]

The service account's JSON key is PLAY_SERVICE_ACCOUNT_JSON; the account is a
user of the app in Play Console, allowed to release it. Python's standard
library and openssl only: the key goes through no one else's code.

One edit of the app: the bundle, R8's mapping for its crash reports, the
track's release (this version alone, rolled out to all), committed. The notes
are CHANGELOG's section as plain text, at most 500 characters, in the store
listing's languages: English for en-*, Chinese for zh-*.

Play refusing it says why. Two refusals it gets past, and says so: an app never
published takes a draft release only, and some apps' changes can't be sent for
review from here; either is then finished in Play Console.
"""
import argparse
import base64
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications"
UPLOAD = "https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"
NOTES_LIMIT = 500


class PlayError(Exception):
    def __init__(self, status, body):
        super().__init__(f"HTTP {status}: {body}")
        self.status = status
        self.body = body


def b64url(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=")


def call(method, url, body=None, headers=None, token=None, raw=False, timeout=120):
    headers = dict(headers or {})
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if body is not None and not isinstance(body, bytes):
        body = json.dumps(body).encode()
        headers.setdefault("Content-Type", "application/json")
    request = urllib.request.Request(url, data=body, method=method, headers=headers)
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response if raw else json.loads(response.read() or b"{}")
    except urllib.error.HTTPError as error:
        raise PlayError(error.code, error.read().decode("utf-8", "replace")) from None


def access_token(account):
    """The service account's token: a JWT signed with its key (RS256, by openssl)."""
    now = int(time.time())
    unsigned = b".".join([
        b64url(json.dumps({"alg": "RS256", "typ": "JWT"}).encode()),
        b64url(json.dumps({"iss": account["client_email"], "scope": SCOPE, "aud": account["token_uri"],
                           "iat": now, "exp": now + 3600}).encode()),
    ])
    # mkstemp makes it readable by this user alone; gone once signed.
    handle, path = tempfile.mkstemp(suffix=".pem")
    try:
        with os.fdopen(handle, "w") as key:
            key.write(account["private_key"])
        signature = subprocess.run(["openssl", "dgst", "-sha256", "-sign", path], input=unsigned,
                                   capture_output=True, check=True).stdout
    finally:
        os.remove(path)
    body = urllib.parse.urlencode({"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
                                   "assertion": (unsigned + b"." + b64url(signature)).decode()}).encode()
    reply = call("POST", account["token_uri"], body, {"Content-Type": "application/x-www-form-urlencoded"})
    return reply["access_token"]


def upload(url, path, token):
    """A file, by a resumable upload: a bundle is too big for a simple one."""
    size = os.path.getsize(path)
    started = call("POST", url + "?uploadType=resumable", b"", token=token, raw=True, headers={
        "X-Upload-Content-Type": "application/octet-stream", "X-Upload-Content-Length": str(size),
        "Content-Type": "application/json; charset=UTF-8"})
    session = started.headers["Location"]
    with open(path, "rb") as file:
        return call("PUT", session, file.read(), {"Content-Type": "application/octet-stream"}, token=token,
                    timeout=900)


def plain(markdown):
    """CHANGELOG's Markdown as Play's notes: plain text, at most NOTES_LIMIT characters.
    Too long, it keeps the lines that fit, the next one up to a sentence's end, and an
    ellipsis; never a heading with nothing under it."""
    lines = []
    for line in markdown.splitlines():
        line = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", line).replace("**", "").replace("`", "").strip()
        if not line:
            if lines and lines[-1][0] != "blank":
                lines.append(("blank", ""))
        elif line.startswith("#"):
            lines.append(("heading", line.lstrip("#").strip()))
        elif re.match(r"[-*]\s", line):
            lines.append(("item", "• " + line[1:].strip()))
        else:
            lines.append(("text", line))
    while lines and lines[-1][0] == "blank":
        lines.pop()
    text = lambda kept: "\n".join(line for _, line in kept)
    if len(text(lines)) <= NOTES_LIMIT:
        return text(lines)
    room = NOTES_LIMIT - 1  # for the ellipsis
    kept = []
    for kind, line in lines:
        if len(text(kept + [(kind, line)])) <= room:
            kept.append((kind, line))
            continue
        part = line[:room - len(text(kept)) - 1]
        ends = [part.rfind(end) + 1 for end in ("。", "；", ". ", "; ") if part.rfind(end) > 0]
        if ends and max(ends) > 40:
            kept.append((kind, part[:max(ends)]))
        break
    while kept and kept[-1][0] in ("blank", "heading"):
        kept.pop()
    return text(kept) + "…"


def release_notes(edit, token, notes):
    """The notes in each language of the store listing that has them; the default language's otherwise."""
    try:
        languages = [listing["language"] for listing in call("GET", f"{edit}/listings", token=token).get("listings", [])]
    except PlayError:
        languages = []
    chosen = [{"language": language, "text": notes[language.split("-")[0]]}
              for language in languages if notes.get(language.split("-")[0])]
    if chosen:
        return chosen
    try:
        default = call("GET", f"{edit}/details", token=token).get("defaultLanguage") or "en-US"
    except PlayError:
        default = "en-US"
    return [{"language": default, "text": notes.get(default.split("-")[0]) or notes["en"]}]


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("package")
    parser.add_argument("bundle")
    parser.add_argument("track")
    parser.add_argument("version")
    parser.add_argument("--notes", required=True)
    parser.add_argument("--notes-zh")
    parser.add_argument("--mapping")
    arguments = parser.parse_args()

    account = json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"])
    token = access_token(account)
    app = f"{API}/{arguments.package}"
    try:
        edit_id = call("POST", f"{app}/edits", {}, token=token)["id"]
    except PlayError as error:
        if error.status == 404:
            print(f"::error::Play has no app {arguments.package} this account can release: is the service account "
                  "a user of the app in Play Console, and has its first bundle been uploaded there by hand?")
        raise
    edit = f"{app}/edits/{edit_id}"

    bundle = upload(f"{UPLOAD}/{arguments.package}/edits/{edit_id}/bundles", arguments.bundle, token)
    code = bundle["versionCode"]
    print(f"bundle {arguments.bundle}: versionCode {code}")
    if arguments.mapping and os.path.exists(arguments.mapping):
        upload(f"{UPLOAD}/{arguments.package}/edits/{edit_id}/apks/{code}/deobfuscationFiles/proguard",
               arguments.mapping, token)
        print(f"mapping {arguments.mapping}")

    notes = {"en": plain(open(arguments.notes, encoding="utf-8").read())}
    if arguments.notes_zh and os.path.exists(arguments.notes_zh):
        notes["zh"] = plain(open(arguments.notes_zh, encoding="utf-8").read())
    release = {"name": arguments.version, "versionCodes": [str(code)], "status": "completed",
               "releaseNotes": release_notes(edit, token, notes)}
    try:
        call("PUT", f"{edit}/tracks/{arguments.track}", {"track": arguments.track, "releases": [release]}, token=token)
    except PlayError as error:
        if "draft app" not in error.body:
            raise
        # An app never published yet takes drafts only.
        release["status"] = "draft"
        call("PUT", f"{edit}/tracks/{arguments.track}", {"track": arguments.track, "releases": [release]}, token=token)
        print(f"::warning::the app is not published on Play yet: {arguments.version} is a draft on {arguments.track}; "
              "roll it out in Play Console")

    try:
        call("POST", f"{edit}:commit", b"", token=token)
    except PlayError as error:
        if "changesNotSentForReview" not in error.body:
            raise
        call("POST", f"{edit}:commit?changesNotSentForReview=true", b"", token=token)
        print("::warning::Play would not send the changes for review from here: send them in Play Console "
              "(Publishing overview)")
    languages = ", ".join(note["language"] for note in release["releaseNotes"])
    print(f"{arguments.version} ({code}) on {arguments.track}, {release['status']}; notes in {languages}")


if __name__ == "__main__":
    try:
        main()
    except PlayError as error:
        print(f"::error::Google Play: {error}")
        sys.exit(1)
