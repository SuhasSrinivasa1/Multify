import json,tempfile,unittest,os
from pathlib import Path
from unittest.mock import patch
import credentials as c, workstation as w

class WorkstationTests(unittest.TestCase):
    def test_every_route_escapes(self):
        with tempfile.TemporaryDirectory() as d:
            h=Path(d); c.save(h,{'alpha':{'api_key':'UNIQUE_KEY_TEST','api_secret':'UNIQUE_SECRET_TEST'}})
            r={'lesson':{},'cases':[{'symbol':'<script>alert(1)</script>','prior':[]}], 'news':[['other','source','<script>x</script>',None,None,'UNASSESSED']], 'range':[], 'history':[]}
            for route in w.ROUTES:
                html=w.view(route,r,{}, {},[],h,{'text':'<script>x</script>'}).decode()
                self.assertIn('Research only',html)
                self.assertNotIn('<script>',html)
                self.assertNotIn('UNIQUE_KEY_TEST',html); self.assertNotIn('UNIQUE_SECRET_TEST',html)
            self.assertEqual(c.public_status(h)[0][1],'Configured; authentication not verified')
            self.assertEqual((h/'credentials.local.json').stat().st_mode&0o777,0o600)
    def test_credentials_check_only_one_request(self):
        import io
        class R(io.BytesIO): pass
        with patch.object(c.urllib.request,'build_opener') as b:
            b.return_value.open.return_value=R(b'{"token":"SECRET_TOKEN","isActive":true}')
            with patch.object(c.time,'time',return_value=1234567890): result=c.check({'api_key':'test_key','api_secret':'test_secret'})
            self.assertTrue(result.startswith('AUTHENTICATED')); self.assertNotIn('SECRET_TOKEN',result)
            req=b.return_value.open.call_args.args[0]; self.assertEqual(req.full_url,c.URL); self.assertEqual(req.method,'POST'); self.assertEqual(b.return_value.open.call_count,1)
            self.assertEqual(json.loads(req.data)['checksum'],c.hashlib.sha256(b'test_secret1234567890').hexdigest())
    def test_unsafe_config_permissions(self):
        with tempfile.TemporaryDirectory() as d:
            h=Path(d); p=h/'credentials.local.json'; p.write_text('{}'); p.chmod(0o644)
            with self.assertRaises(PermissionError): c.load(h)
if __name__=='__main__': unittest.main()
