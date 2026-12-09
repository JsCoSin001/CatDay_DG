package vn.catday.dg
import org.junit.Assert.*
import org.junit.Test
class LabelDataTest {
    private val e=ExportSegmentLabel(187,"TP.32400606","QA Cable",200,500,300,1129,"SOURCE","DH001_01","A","worker","2026-12-08")
    @Test fun qrMatchesApprovedVector(){assertEquals("xuat;v1;le;187;TP.32400606;200;500;300;1129;DH001_01",QrXuatKhoBuilder.build(e))}
    @Test fun percentEncodingCanonical(){assertEquals("xuat;v1;le;187;A%3BB%25%2B;200;500;300;1129;%C4%91",QrXuatKhoBuilder.build(e.copy(productCode="A;B%+",planCode="đ")))}
    @Test fun sameLengthDifferentHistoryDistinct(){assertNotEquals(QrXuatKhoBuilder.build(e),QrXuatKhoBuilder.build(e.copy(historyId=188)))}
    @Test fun remainingUsesStableQrAndNoZeroLabel(){val r=RemainingReelLabel("cuontp;B;500;ABC",e.productCode,e.productName,1129,"SOURCE",300,0,300,"worker","2026-12-08");val labels=TemCuonDayBuilder.build(CutLabelData(e,r));assertEquals(2,labels.size);assertEquals(r.rawQr,labels[1].qr);assertEquals(1,TemCuonDayBuilder.build(CutLabelData(e,r.copy(lengthM=0))).size);assertEquals(1,TemCuonDayBuilder.build(CutLabelData(e,null)).size)}
}
