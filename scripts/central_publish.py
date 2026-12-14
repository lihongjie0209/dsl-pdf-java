#!/usr/bin/env python3
"""Sonatype Central client. Credentials are consumed only from injected environment."""
import argparse
import base64
import json
import os
from pathlib import Path
import urllib.error
import urllib.parse
import urllib.request
import uuid

BASE = 'https://central.sonatype.com/api/v1/publisher/'

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None

def request(endpoint, data=b'', content_type=None):
    username = os.environ['CENTRAL_TOKEN_USERNAME']
    password = os.environ['CENTRAL_TOKEN_PASSWORD']
    # Required HTTP authentication encoding; never log this value or headers.
    authorization = base64.b64encode((username + ':' + password).encode()).decode()
    headers = {'Authorization': 'Bearer ' + authorization}
    if content_type:
        headers['Content-Type'] = content_type
    req = urllib.request.Request(BASE + endpoint, data=data, headers=headers, method='POST')
    try:
        with urllib.request.build_opener(NoRedirect).open(req, timeout=180) as response:
            return response.status, response.read()
    except urllib.error.HTTPError as error:
        # Do not dump response bodies, request headers, or injected credentials.
        raise RuntimeError('Central HTTP %s for %s' % (error.code, endpoint.split('?')[0])) from None

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['probe', 'upload', 'status', 'publish'])
    parser.add_argument('--bundle', type=Path)
    parser.add_argument('--deployment')
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    if args.action == 'probe':
        try:
            status, body = request('status?id=00000000-0000-0000-0000-000000000000')
            print('Central authenticated probe HTTP', status)
        except RuntimeError as error:
            if 'HTTP 404 ' in str(error):
                print('Central accepted request; probe deployment does not exist (HTTP 404).')
            else:
                raise
        return
    if args.action == 'upload':
        if not args.bundle or not args.bundle.is_file() or not args.output:
            parser.error('upload requires --bundle and --output')
        boundary = 'dslpdf' + uuid.uuid4().hex
        data = ('--%s\r\nContent-Disposition: form-data; name="bundle"; filename="central-bundle.zip"\r\nContent-Type: application/octet-stream\r\n\r\n' % boundary).encode()
        data += args.bundle.read_bytes() + ('\r\n--%s--\r\n' % boundary).encode()
        query = urllib.parse.urlencode({'name': 'dsl-pdf-java-0.1.0', 'publishingType': 'USER_MANAGED'})
        status, body = request('upload?' + query, data, 'multipart/form-data; boundary=' + boundary)
        deployment = str(uuid.UUID(body.decode().strip()))
        args.output.write_text(json.dumps({'deploymentId': deployment, 'httpStatus': status}) + '\n')
        print('Uploaded Central deployment:', deployment)
        return
    if not args.deployment:
        parser.error('status/publish require --deployment')
    deployment = str(uuid.UUID(args.deployment))
    if args.action == 'publish':
        status, body = request('deployment/' + deployment)
        print('Central publish accepted:', status)
    else:
        status, body = request('status?' + urllib.parse.urlencode({'id': deployment}))
        result = json.loads(body)
        # Only known deployment state and validation fields are reported.
        safe = {key: result[key] for key in ['deploymentId', 'deploymentState', 'errors', 'purls'] if key in result}
        if args.output:
            args.output.write_text(json.dumps(safe, indent=2) + '\n')
        print(json.dumps(safe, ensure_ascii=False))

if __name__ == '__main__':
    try:
        main()
    except (RuntimeError, urllib.error.URLError, KeyError) as error:
        raise SystemExit(str(error))
