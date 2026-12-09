<?php
namespace App\Services\B4;

use App\Support\B3\B3Exception;

final class ExportQrCodec
{
    public static function invalid(): never { throw B3Exception::make('EXPORT_QR_INVALID','Mã QR xuất kho không hợp lệ.',422); }
    public static function number(string $value, bool $positive = false): int
    {
        if (!preg_match('/^(0|-?[1-9][0-9]*)$/D',$value)) self::invalid();
        $n=filter_var($value,FILTER_VALIDATE_INT);
        if ($n===false || ($positive && $n<=0)) self::invalid();
        return $n;
    }
    private static function text(string $s): string
    {
        $v=rawurldecode($s);
        if ($v==='' || !preg_match('//u',$v) || preg_match('/[\x00-\x1f\x7f]/',$v) || rawurlencode($v)!==$s) self::invalid();
        return $v;
    }
    public function parse(string $raw): array
    {
        $raw=trim($raw);
        if ($raw==='' || !preg_match('//u',$raw) || preg_match('/[\x00-\x1f\x7f]/',$raw) || preg_match_all('/./us',$raw)>2000) self::invalid();
        $p=explode(';',$raw);
        if (strcasecmp(trim($p[0]),'xuat')===0) {
            if (count($p)!==10 || array_slice($p,0,3)!==['xuat','v1','le']) self::invalid();
            return ['kind'=>'le','history_id'=>self::number($p[3],true),'product_code'=>self::text($p[4]),'length_m'=>self::number($p[5],true),'start_marker'=>self::number($p[6]),'end_marker'=>self::number($p[7]),'source_id'=>self::number($p[8],true),'plan_code'=>self::text($p[9]),'raw_qr'=>$raw];
        }
        if (count($p)<3 || strcasecmp(trim($p[0]),'cuontp')!==0 || trim($p[1])==='') self::invalid();
        $len=self::number(trim($p[2]),true);
        if ($len>2147483647) self::invalid();
        return ['kind'=>'chan','ma_bin'=>trim($p[1]),'length_m'=>$len,'raw_qr'=>$raw];
    }
}
