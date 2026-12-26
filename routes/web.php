<?php
use App\Http\Controllers\AuthController;
use App\Http\Controllers\B3\PlanController;
use App\Http\Controllers\B3\ScanController;
use App\Http\Controllers\B3\ExecutionController;
use App\Http\Controllers\B3\SimplePlanController;
use Illuminate\Support\Facades\Route;

// Anh chốt 23/12: không dùng trang web B3/B2 nữa, chỉ app Android gọi các API dưới đây.
Route::post('/login',[AuthController::class,'login'])->middleware('throttle:10,1');
Route::post('/logout',[AuthController::class,'logout'])->middleware('auth');
Route::post('/api/account/password', [AuthController::class, 'changePassword'])
    ->middleware(['auth', 'active.user', 'throttle:5,1']);
Route::get('/api/b3/session',[AuthController::class,'status'])->middleware(['b3.request-id','auth','active.user']);
Route::middleware(['b3.request-id','auth','active.user'])->group(function(){
 Route::get('/api/b3/plans',[PlanController::class,'index']);
 Route::get('/api/b3/plans/{id}/worklist',[PlanController::class,'worklist']);
 Route::get('/api/b3/worklist',[PlanController::class,'all']);
 Route::get('/api/b3/nguoi-cat',[PlanController::class,'nguoiCat']);
 Route::get('/api/b3/ke-hoach-chua-nhan',[PlanController::class,'chuaNhan']);
 Route::post('/api/b3/ke-hoach/{id}/da-nhan',[PlanController::class,'daNhan'])->whereNumber('id');
 Route::post('/api/b3/scan/resolve',[ScanController::class,'resolve']);
 Route::post('/api/b3/execute/take-whole',[ExecutionController::class,'takeWhole']);
 Route::post('/api/b3/execute/cut',[ExecutionController::class,'cut']);
 Route::get('/api/b3/cut-session',[ExecutionController::class,'cutSession']);
 Route::get('/api/b3/cuts/{id}/label',[ExecutionController::class,'cutLabel'])->whereNumber('id');
 Route::get('/api/b3/operations/{token}', \App\Http\Controllers\B3\MobileOperationController::class)->whereUuid('token');
});

// Create-only planning: independent of the existing execution/ownership endpoints.
Route::prefix('/api/b3/simple-plan')->middleware(['b3.request-id','auth','active.user'])->group(function(){
    Route::post('/import',[SimplePlanController::class,'import'])->middleware('throttle:20,1');
    Route::post('/status',[SimplePlanController::class,'status']);
    Route::post('/details',[SimplePlanController::class,'details']);
    Route::post('/inventory',[SimplePlanController::class,'inventory']);
    Route::post('/save',[SimplePlanController::class,'save']);
});

// B4 uses the same authenticated HTTPS session, not the B3 ownership scope.
Route::prefix('/api/b4')->middleware(['b3.request-id','auth','active.user'])->group(function(){
    Route::get('/plans',[\App\Http\Controllers\B4\ExportController::class,'plans']);
    Route::get('/plans/{id}/summary',[\App\Http\Controllers\B4\ExportController::class,'summary'])->whereNumber('id');
    Route::post('/scan/resolve',[\App\Http\Controllers\B4\ExportController::class,'resolve']);
    Route::post('/confirm',[\App\Http\Controllers\B4\ExportController::class,'confirm']);
    Route::post('/recovery/status',[\App\Http\Controllers\B4\ExportController::class,'recovery']);
});

// Kiểm kê Android (spec mục 7.5): cùng phiên HTTPS như B4; quyền Admin/Wh/Worker_WH kiểm trong KiemKeService.
Route::prefix('/api/kiem-ke')->middleware(['b3.request-id','auth','active.user'])->group(function(){
    Route::get('/trang-thai',[\App\Http\Controllers\KiemKe\KiemKeController::class,'trangThai']);
    Route::post('/quet',[\App\Http\Controllers\KiemKe\KiemKeController::class,'quet']);
    Route::post('/cuon-chan-so-luong',[\App\Http\Controllers\KiemKe\KiemKeController::class,'cuonChanSoLuong']);
    Route::post('/cuon-le',[\App\Http\Controllers\KiemKe\KiemKeController::class,'cuonLe']);
    Route::post('/cho-xuat-le',[\App\Http\Controllers\KiemKe\KiemKeController::class,'choXuatLe']);
    Route::post('/cuon-le-moi',[\App\Http\Controllers\KiemKe\KiemKeController::class,'cuonLeMoi']);
    Route::post('/chua-dinh-danh',[\App\Http\Controllers\KiemKe\KiemKeController::class,'chuaDinhDanh']);
    Route::get('/san-pham',[\App\Http\Controllers\KiemKe\KiemKeController::class,'sanPham']);
    Route::get('/dong-cua-toi',[\App\Http\Controllers\KiemKe\KiemKeController::class,'dongCuaToi']);
    Route::get('/dong/{id}',[\App\Http\Controllers\KiemKe\KiemKeController::class,'chiTiet']);
    Route::post('/xoa',[\App\Http\Controllers\KiemKe\KiemKeController::class,'xoa']);
});
