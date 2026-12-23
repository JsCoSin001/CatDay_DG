<?php

namespace Tests\Feature;

// use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class ExampleTest extends TestCase
{
    /**
     * Anh chốt 23/12: không dùng trang web nữa, chỉ app Android gọi máy chủ.
     */
    public function test_trang_chu_web_da_tat(): void
    {
        $this->get('/')->assertNotFound();
    }
}
