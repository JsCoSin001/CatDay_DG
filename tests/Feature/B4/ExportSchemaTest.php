<?php
namespace Tests\Feature\B4;
use Tests\TestCase;
use Tests\Support\CreatesB4Schema;
use Illuminate\Support\Facades\DB;
final class ExportSchemaTest extends TestCase
{
    use CreatesB4Schema;
    public function test_adds_exact_four_columns_per_history_and_preserves_rows():void
    {
        $this->createB4Schema(false);
        $old=[];foreach(['LichSuCat','LichSuLayCuon'] as $t)$old[$t]=DB::table($t)->orderBy('id')->get()->map(fn($r)=>(array)$r)->all();
        $this->applyB4Schema();
        foreach($old as $t=>$rows){$new=DB::table($t)->orderBy('id')->get()->map(fn($r)=>(array)$r)->all();foreach($new as $idx=>$r)$this->assertSame($rows[$idx]+['FlgXuatKho'=>0,'NguoiXacNhanXuat'=>null,'ThoiGianXuatKho'=>null,'GhiChuXuatKho'=>null],$r);}
    }
    public function test_invalid_flag_and_metadata_rejected():void
    {
        $this->createB4Schema();
        foreach(['LichSuCat','LichSuLayCuon'] as $t)foreach([['FlgXuatKho'=>2],['FlgXuatKho'=>-1],['FlgXuatKho'=>null],['FlgXuatKho'=>1],['GhiChuXuatKho'=>'orphan']] as $bad){try{DB::table($t)->where('id',900001)->update($bad);$this->fail('Invalid metadata accepted');}catch(\Illuminate\Database\QueryException $e){$this->assertSame(0,(int)DB::table($t)->where('id',900001)->value('FlgXuatKho'));}}
    }
}
