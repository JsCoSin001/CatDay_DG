<?php
namespace Tests\Feature\B3;
use Tests\TestCase;
class B3PageTest extends TestCase
{
    /** Anh chốt 23/12: tắt trang web B3/B2, chỉ còn API cho app Android. */
    public function test_trang_web_b3_va_b2_da_tat():void
    {
        foreach(['/','/b3','/b3/simple-plan'] as $duongDan)$this->get($duongDan)->assertNotFound();
        $this->getJson('/api/b3/session')->assertUnauthorized();
    }
}
