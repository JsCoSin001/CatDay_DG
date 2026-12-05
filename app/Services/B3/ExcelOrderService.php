<?php
namespace App\Services\B3;

use DOMDocument;
use DOMXPath;
use ZipArchive;

/** Fixed ERP template, never executes formulas or persists an uploaded file. */
final class ExcelOrderService
{
    private const HEADERS = ['C'=>'Số đơn hàng','D'=>'Đối tượng công nợ','G'=>'[Vật tư hàng hóa]-->Mã','H'=>'Vật tư hàng hóa','I'=>'[Vật tư hàng hóa]-->Đvt','J'=>'Số lượng'];
    private const LIMIT = 8 * 1024 * 1024;
    public static function normalizeRows(array $rows): array
    {
        foreach (self::HEADERS as $column=>$header) {
            if (trim((string)($rows[6][$column] ?? '')) !== $header) SimplePlanRules::fail("Sai mẫu Excel: ô {$column}6 phải là {$header}.", 'EXCEL_INVALID');
        }
        ksort($rows, SORT_NUMERIC);
        $order = $recipient = null; $out = [];
        foreach ($rows as $number=>$row) {
            if ($number <= 6) continue;
            // Blank rows and the ERP signature/footer (only column A) are ignored.
            $fields = array_map(fn($c)=>trim((string)($row[$c] ?? '')), range('B','J'));
            if (!array_filter($fields, fn($v)=>$v!=='')) continue;
            $base=trim((string)($row['C']??'')); $customer=trim((string)($row['D']??''));
            $code=trim((string)($row['G']??'')); $unit=trim((string)($row['I']??''));
            if ($base==='' || $customer==='' || $code==='' || strlen($base)>200 || strlen($customer)>1000 || strlen($code)>200 || !in_array($unit,['mét','Mét','m','M'],true)) {
                SimplePlanRules::fail("Dòng $number: thiếu số đơn hàng, đối tượng công nợ, mã vật tư hoặc đơn vị không phải mét.",'EXCEL_INVALID');
            }
            if ($order!==null && ($order!==$base || $recipient!==$customer)) SimplePlanRules::fail("Dòng $number: mỗi file chỉ được có một đơn hàng và một đối tượng công nợ.",'EXCEL_INVALID');
            $order=$base; $recipient=$customer;
            try { $quantity=SimplePlanRules::integer(trim((string)($row['J']??''))); }
            catch (\App\Support\B3\B3Exception $e) { SimplePlanRules::fail("Dòng $number: số lượng phải là số nguyên dương.",'EXCEL_INVALID'); }
            $out[]=['row'=>(int)$number,'code'=>$code,'name'=>trim((string)($row['H']??'')),'quantity'=>$quantity];
            if(count($out)>1000) SimplePlanRules::fail('File vượt giới hạn 1.000 dòng vật tư.','EXCEL_INVALID');
        }
        if (!$out) SimplePlanRules::fail('File không có dòng vật tư.','EXCEL_INVALID');
        return ['order'=>$order,'recipient'=>$recipient,'rows'=>$out];
    }

    public function read(string $path): array
    {
        if (!class_exists(ZipArchive::class) || !class_exists(DOMDocument::class)) SimplePlanRules::fail('Máy chủ cần bật PHP extension zip và dom để đọc Excel.','EXCEL_EXTENSION',503);
        if (!is_file($path) || filesize($path)>self::LIMIT) SimplePlanRules::fail('File Excel vượt giới hạn 8 MB.','EXCEL_INVALID');
        $zip=new ZipArchive();
        if ($zip->open($path, ZipArchive::RDONLY)!==true) SimplePlanRules::fail('Không đọc được file .xlsx.','EXCEL_INVALID');
        try {
            $total=0;
            if ($zip->numFiles>300) SimplePlanRules::fail('Cấu trúc Excel quá lớn.','EXCEL_INVALID');
            for($i=0;$i<$zip->numFiles;$i++) {
                $stat=$zip->statIndex($i);
                if(!$stat || ($total+=(int)$stat['size'])>32*1024*1024) SimplePlanRules::fail('Dữ liệu giải nén Excel quá lớn.','EXCEL_INVALID');
            }
            $wb=$this->xml($zip,'xl/workbook.xml');
            $sheets=$wb->query('//*[local-name()="sheets"]/*[local-name()="sheet"]');
            if($sheets->length!==1) SimplePlanRules::fail('File Excel phải có đúng một sheet đơn hàng.','EXCEL_INVALID');
            $rid=$sheets->item(0)->getAttributeNS('http://schemas.openxmlformats.org/officeDocument/2006/relationships','id');
            $rels=$this->xml($zip,'xl/_rels/workbook.xml.rels'); $target=null;
            foreach($rels->query('//*[local-name()="Relationship"]') as $rel) {
                if($rel->getAttribute('Id')===$rid && str_ends_with($rel->getAttribute('Type'),'/worksheet') && $rel->getAttribute('TargetMode')!=='External') $target=$rel->getAttribute('Target');
            }
            if(!is_string($target) || !preg_match('~^(?:/xl/)?worksheets/[A-Za-z0-9_-]+\.xml$~D',$target)) SimplePlanRules::fail('Không tìm thấy sheet đơn hàng hợp lệ.','EXCEL_INVALID');
            $sheet=$this->xml($zip,str_starts_with($target,'/')?substr($target,1):'xl/'.$target);
            $shared=[];
            if($zip->locateName('xl/sharedStrings.xml')!==false) {
                $ss=$this->xml($zip,'xl/sharedStrings.xml');
                foreach($ss->query('//*[local-name()="si"]') as $si) {
                    $s=''; foreach($ss->query('./*[local-name()="t"]|./*[local-name()="r"]/*[local-name()="t"]',$si) as $t) $s.=$t->textContent;
                    $shared[]=$s;
                }
            }
            $rows=[];
            foreach($sheet->query('//*[local-name()="sheetData"]/*[local-name()="row"]') as $r) {
                $n=(int)$r->getAttribute('r'); if($n<6)continue;
                foreach($sheet->query('./*[local-name()="c"]',$r) as $c) {
                    if(!preg_match('/^([B-J])([0-9]+)$/D',$c->getAttribute('r'),$m) || (int)$m[2]!==$n)continue;
                    if($sheet->query('./*[local-name()="f"]',$c)->length) SimplePlanRules::fail("Dòng $n: không hỗ trợ công thức trong vùng dữ liệu.",'EXCEL_INVALID');
                    $type=$c->getAttribute('t'); $v=$sheet->query('./*[local-name()="v"]',$c)->item(0)?->textContent??'';
                    if($type==='s') {
                        if(!ctype_digit($v) || !array_key_exists((int)$v,$shared)) SimplePlanRules::fail("Dòng $n: chuỗi Excel không hợp lệ.",'EXCEL_INVALID');
                        $v=$shared[(int)$v];
                    } elseif($type==='inlineStr') {
                        $v=''; foreach($sheet->query('./*[local-name()="is"]/*[local-name()="t"]|./*[local-name()="is"]/*[local-name()="r"]/*[local-name()="t"]',$c) as $t)$v.=$t->textContent;
                    } elseif(in_array($type,['e','b'],true)) SimplePlanRules::fail("Dòng $n: giá trị Excel không hợp lệ.",'EXCEL_INVALID');
                    $rows[$n][$m[1]]=$v;
                }
            }
            return self::normalizeRows($rows);
        } finally { $zip->close(); }
    }
    private function xml(ZipArchive $zip,string $name): DOMXPath
    {
        $stat=$zip->statName($name);
        if(!$stat || $stat['size']>self::LIMIT) SimplePlanRules::fail('Thiếu hoặc quá lớn: '.$name,'EXCEL_INVALID');
        $raw=$zip->getFromName($name);
        if(!is_string($raw)||preg_match('/<!\s*(DOCTYPE|ENTITY)/i',$raw)) SimplePlanRules::fail('XML Excel không hợp lệ.','EXCEL_INVALID');
        $doc=new DOMDocument();
        if(!@$doc->loadXML($raw, LIBXML_NONET|LIBXML_NOERROR|LIBXML_NOWARNING) || $doc->doctype!==null) SimplePlanRules::fail('Không đọc được XML Excel.','EXCEL_INVALID');
        return new DOMXPath($doc);
    }
}
