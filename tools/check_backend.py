"""Read-only connection/schema check; never prints credentials or table rows."""
import json
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError

props = dict(line.split('=', 1) for line in Path('local.properties').read_text().splitlines() if '=' in line)
url = props['supabase.url'].replace('\\:', ':').rstrip('/')
key = props['supabase.publishableKey']
for endpoint in ('/auth/v1/settings', '/rest/v1/houses?select=id,name,emoji&limit=0', '/rest/v1/house_members?select=house_id,user_id,role&limit=0', '/rest/v1/profiles?select=id,display_name,avatar_color&limit=0', '/rest/v1/tasks?select=*&limit=0'):
    try:
        request = Request(url + endpoint, headers={'apikey': key})
        with urlopen(request, timeout=20) as response:
            data = json.load(response)
        if endpoint.startswith('/auth'):
            print(json.dumps({'endpoint': endpoint, 'status': 200, 'anonymous_enabled': data.get('external', {}).get('anonymous_users', False)}))
        elif isinstance(data, list):
            print(json.dumps({'endpoint': endpoint, 'status': 200, 'result': 'Table accessible; query limited to zero rows'}))
        else:
            paths = data.get('paths', {})
            definitions = data.get('definitions', {})
            print(json.dumps({'endpoint': endpoint, 'status': 200, 'paths': list(paths), 'schemas': {
                name: schema.get('properties', {}) for name, schema in definitions.items()
            }, 'rpc': {name: spec.get('post', {}).get('parameters', []) for name, spec in paths.items() if '/rpc/' in name}}))
    except HTTPError as error:
        print(json.dumps({'endpoint': endpoint, 'status': error.code, 'message': error.read().decode()[:300]}))
    except URLError as error:
        print(json.dumps({'endpoint': endpoint, 'error': str(error.reason)}))
