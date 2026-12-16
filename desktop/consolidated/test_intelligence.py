import base64, json, tempfile, unittest, zipfile
from pathlib import Path
from unittest.mock import patch
import intelligence as i

class IntelligenceTests(unittest.TestCase):
    def test_context_tags(self):
        tags,ext=i.classify({'ltp':110,'vwap':100,'atr14':2,'rsi14':80,'rsi_slope':-1,'rvol':2})
        self.assertEqual(ext,5); self.assertIn('HIGH_RSI_FALLING',tags)
        self.assertIn('VWAP_UNKNOWN',i.classify({})[0])
    def test_ingestion_and_no_lookahead(self):
        with tempfile.TemporaryDirectory() as d:
            home=Path(d); path=home/'logs.zip'; t=1793591401961
            rec={'id':1,'symbol':'X','generatedAtMs':t,'lastObservedAtMs':t+1000,'entryPrice':110,'reason':'Recorded reason','marketRegime':'BREADTH_BULL','maxFavourablePct':.6,'targetPct':1.116}
            factors=[{'snapshot_key':str(n),'symbol':'X','evaluation_completed_at_ms':t+offset,'candle_interval_minutes':5,'source':'SHADOW_ONLY','features':{'ltp':price}} for n,(offset,price) in enumerate([(-60000,100),(1000,200)])]
            with zipfile.ZipFile(path,'w') as z:
                z.writestr('settings.json',json.dumps({'version':'7.9.34'})); z.writestr('fixed_recommendations.json',json.dumps([rec])); z.writestr('fixed_factor_snapshots.jsonl','\n'.join(map(json.dumps,factors)))
            i.ingest(home,path); i.ingest(home,path); r=i.snapshot(home); second=i.snapshot(home)
            self.assertEqual(len(r['cases']),1); self.assertAlmostEqual(r['cases'][0]['prior'][0]['drift_pct'],10); self.assertEqual(r['cases'][0]['reason'],'Recorded reason'); self.assertEqual(len(second['history']),1)
            self.assertNotIn('Recorded reason',i.canon(r['lesson'])); self.assertNotIn('SHADOW_ONLY',i.canon(r['lesson']))
    def test_studies_reject_future_and_pair(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); t=1793591401961; day=str(i.core.stamp(t).date())
            x=dict(feature='news',condition='bull',pair_id='A',day=day,source_id='source',available_ms=t-1,decision_ms=t,horizon_min=15,net_pct=.1,arm='baseline')
            y=dict(x,arm='challenger',net_pct=.4); bad=dict(x,pair_id='B',available_ms=t+1)
            (p/'studies.jsonl').write_text('\n'.join(map(json.dumps,[x,y,bad])))
            rows,errors=i.study(p); self.assertEqual(errors,1); self.assertEqual(rows[0]['pairs'],1); self.assertAlmostEqual(rows[0]['mean_delta_pct'],.3)
    def test_sync_refuses_public(self):
        with patch.object(i,'gh',return_value=json.dumps({'private':False,'full_name':'owner/repo'})) as gh:
            with self.assertRaises(ValueError): i.sync(Path('.'),'owner/repo',{})
            self.assertEqual(gh.call_count,1)
    def test_private_sync_is_content_addressed(self):
        import subprocess
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); r=i.snapshot(p); value=r['lesson']; ident=r['lesson_id']; calls=[]
            def fake(args,data=None):
                calls.append((args,data))
                if args==['repos/owner/repo']: return json.dumps({'private':True,'full_name':'owner/repo','default_branch':'main'})
                if '--method' in args and 'PUT' in args:
                    self.assertEqual(json.loads(base64.b64decode(data['content'])),value); return '{}'
                if args[0].endswith('/'+ident+'.json'): raise subprocess.CalledProcessError(1,args)
                return json.dumps([])
            with patch.object(i,'gh',side_effect=fake): self.assertEqual(i.sync(p,'owner/repo',r)['state'],'SYNCED')
            self.assertTrue(any(data for _,data in calls))
    def test_news_categories(self):
        self.assertEqual(i.category('Quarterly financial results'),'earnings'); self.assertEqual(i.category('Director resignation'),'management')
if __name__=='__main__': unittest.main()
