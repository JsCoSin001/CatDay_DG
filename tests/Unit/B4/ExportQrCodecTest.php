<?php
namespace Tests\Unit\B4;
use PHPUnit\Framework\TestCase;
use App\Services\B4\ExportQrCodec;
use App\Support\B3\B3Exception;
final class ExportQrCodecTest extends TestCase
{
    public function test_canonical_utf8_and_markers():void
    {
        $r=(new ExportQrCodec())->parse('xuat;v1;le;187;A%3BB%25%2B;200;500;300;1129;%C4%91');
        $this->assertSame(['A;B%+',200,500,300,'đ'],[$r['product_code'],$r['length_m'],$r['start_marker'],$r['end_marker'],$r['plan_code']]);
    }
    public function test_rejects_malformed_and_overflow():void
    {
        foreach(['xuat;v1;le;9223372036854775808;A;1;1;0;2;P','xuat;v2;le;1;A;1;1;0;2;P','xuat;v1;le;01;A;1;1;0;2;P','xuat;v1;le;1;%FF;1;1;0;2;P','xuat;v1;le;1;A%2b;1;1;0;2;P'] as $raw){try{(new ExportQrCodec())->parse($raw);$this->fail('Invalid QR accepted');}catch(B3Exception $e){$this->assertSame('EXPORT_QR_INVALID',$e->errorCode);}}
    }
}
