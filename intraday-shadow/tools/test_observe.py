import unittest,observe as o
class OfflineDepth(unittest.TestCase):
    def setUp(self):
        self.db=o.database(':memory:');self.r=o.Recorder(self.db)
        self.row={'tsInMillis':1767000000,'buyBook':{1:{'price':100,'qty':3},2:{'price':99,'qty':2}},'sellBook':{1:{'price':101,'qty':2}}}
        self.t=1767000000000
    def test_book(self):
        self.assertEqual(o.depth(self.row),(self.t,100,3,101,2))
        self.assertTrue(self.r.event('ABC',self.row,self.t))
        self.assertFalse(self.r.event('ABC',self.row,self.t))
    def test_disconnect_resume(self):
        self.r.disconnect()
        self.assertFalse(self.r.event('ABC',self.row,self.t+4000))
        self.assertTrue(self.r.gap)
        self.assertTrue(self.r.event('ABC',dict(self.row,tsInMillis=self.t+5000),self.t+5100))
        self.assertFalse(self.r.gap)
        self.assertFalse(self.r.event('ABC',self.row,self.t+100))
    def test_no_interpolation(self):
        self.r.event('ABC',self.row,self.t+200)
        events=[dict(kind='SIGNAL',state='Observed',type='RELEASE',symbol='ABC',at=self.t)]
        rows=list(o.align(self.db,events))
        self.assertEqual(rows[0][6],100);self.assertIsNone(rows[1][6])
    def test_crossed_rejected(self):
        self.row['sellBook'][1]['price']=99
        self.assertFalse(self.r.event('ABC',self.row,self.t))
if __name__=='__main__':unittest.main()
