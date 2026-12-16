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
    def test_alpha_only_and_tls_diagnostics(self):
        import ssl, socket, urllib.error
        with tempfile.TemporaryDirectory() as d:
            h=Path(d); c.save(h,{'alpha':{'api_key':'a','api_secret':'b'},'beta':{'api_key':'c','api_secret':'d'}})
            self.assertEqual(len(c.public_status(h)),1)
            with patch.object(c.urllib.request,'build_opener') as b:
                b.return_value.open.side_effect=urllib.error.URLError(ssl.SSLCertVerificationError('test'))
                self.assertTrue(c.check(c.load(h)['alpha']).startswith('TLS_CERTIFICATE_VERIFICATION_FAILED'))
                b.return_value.open.side_effect=urllib.error.URLError(socket.gaierror('test'))
                self.assertTrue(c.check(c.load(h)['alpha']).startswith('DNS_LOOKUP_FAILED'))
    def test_daily_check_at_most_once(self):
        from datetime import datetime
        from zoneinfo import ZoneInfo
        with tempfile.TemporaryDirectory() as d:
            h=Path(d); c.save(h,{'alpha':{'api_key':'a','api_secret':'b'}})
            with patch.object(c,'datetime') as dt, patch.object(c,'check',return_value='TEST') as check:
                dt.now.return_value=datetime(2026,12,16,8,31,tzinfo=ZoneInfo('Asia/Kolkata'))
                self.assertEqual(c.daily_check(h)['state'],'TEST'); self.assertEqual(c.daily_check(h)['state'],'TEST'); self.assertEqual(check.call_count,1)
    def test_unsafe_config_permissions(self):
        with tempfile.TemporaryDirectory() as d:
            h=Path(d); p=h/'credentials.local.json'; p.write_text('{}'); p.chmod(0o644)
            with self.assertRaises(PermissionError): c.load(h)

class StudioTests(unittest.TestCase):
    def test_filters_and_coverage(self):
        with tempfile.TemporaryDirectory() as d:
            h=Path(d)
            r={'lesson':{},'cases':[{'symbol':'VESUVIUS','slot':'09:15-09:30','mfe':1.2,'target':1.116,'prior':[]},{'symbol':'KDDL','slot':'09:30-09:45','mfe':.2,'prior':[]}], 'news':[['earnings','NSE','Quarterly result',None,None,'UNASSESSED'],['contract','NSE','Order received',None,None,'UNASSESSED']]}
            fixed=w.view('/fixed',r,{}, {},[],h,{}, {'q':'vesuvius','filter':'09:15-09:30'}).decode()
            self.assertIn('Showing 1 of 2 records',fixed); self.assertIn('VESUVIUS',fixed); self.assertNotIn('KDDL',fixed)
            news=w.view('/news',r,{}, {},[],h,{}, {'filter':'contract'}).decode()
            self.assertIn('Order received',news); self.assertNotIn('Quarterly result',news)
            self.assertIn('No live data adapter',w.view('/studies',r,{}, {},[],h,{}).decode())
            self.assertIn('No desktop Forecast engine',w.view('/forecast',r,{}, {},[],h,{}).decode())
            self.assertEqual(len(w.ROUTES),15)
        self.assertTrue({'/evidence','/llm-benchmarks','/engineering'}.issubset(w.ROUTES))
    def test_missing_slots_distinct_from_failure(self):
        body=w.slots({'fixed_slots':[['v','day','09:15-09:30',1,1,0,0,0,0]]})
        self.assertEqual(body.count('class="barrow"'),7)
        self.assertIn('0/1',body); self.assertIn('No data',body)

if __name__=='__main__': unittest.main()
