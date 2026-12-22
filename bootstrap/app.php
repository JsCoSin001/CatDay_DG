<?php

use App\Support\B3\B3Exception;
use Illuminate\Auth\AuthenticationException;
use Illuminate\Foundation\Application;
use Illuminate\Foundation\Configuration\Exceptions;
use Illuminate\Foundation\Configuration\Middleware;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Log;

return Application::configure(basePath: dirname(__DIR__))
    ->withRouting(
        web: __DIR__.'/../routes/web.php',
        commands: __DIR__.'/../routes/console.php',
        health: '/up',
    )
    ->withMiddleware(function (Middleware $middleware): void {
        $middleware->web(prepend: [\App\Http\Middleware\ScanDiagnostics::class]);
        $middleware->appendToPriorityList(
            \Illuminate\Session\Middleware\StartSession::class,
            \App\Http\Middleware\ScanDiagnostics::class,
        );
        $middleware->alias([
            'active.user' => \App\Http\Middleware\EnsureActiveUser::class,
            'b3.request-id' => \App\Http\Middleware\B3RequestId::class,
        ]);
        $middleware->trustProxies(
            at: env('TRUSTED_PROXIES', '*'),
            headers: Request::HEADER_X_FORWARDED_FOR |
                Request::HEADER_X_FORWARDED_HOST |
                Request::HEADER_X_FORWARDED_PORT |
                Request::HEADER_X_FORWARDED_PROTO |
                Request::HEADER_X_FORWARDED_AWS_ELB,
        );
    })
    ->withExceptions(function (Exceptions $exceptions): void {
        // B4 errors never infer rollback from HTTP status. Do not include SQL or request data.
        $exceptions->dontReportWhen(fn (\Throwable $e) => app()->bound('request') && request()->is('api/b4/*','api/kiem-ke/*'));
        $exceptions->render(function (\Throwable $e, Request $request) {
            if (!$request->is('api/b4/*','api/kiem-ke/*')) return null;
            $status=500; $code='EXECUTION_FAILED'; $message='Chưa xác định được kết quả xử lý.';
            if ($e instanceof B3Exception) { $status=$e->httpStatus; $code=$e->errorCode; $message=$e->getMessage(); }
            elseif ($e instanceof AuthenticationException) {$status=401;$code='AUTH_REQUIRED';$message='Vui lòng đăng nhập lại.';}
            elseif ($e instanceof \Symfony\Component\HttpKernel\Exception\HttpExceptionInterface) {
                $status=$e->getStatusCode();$code=match($status){419=>'CSRF_TOKEN_MISMATCH',403=>'EXPORT_FORBIDDEN',404=>'EXPORT_NOT_FOUND',default=>'REQUEST_REJECTED'};
                $message='Yêu cầu không được xử lý. Vui lòng kiểm tra phiên và dữ liệu.';
            } elseif ($e instanceof \Illuminate\Validation\ValidationException) {$status=422;$code='EXPORT_QR_INVALID';$message='Dữ liệu không hợp lệ.';}
            $body=['success'=>false,'error_code'=>$code,'message'=>$message,'request_id'=>$request->attributes->get('b3_request_id')];
            if ($e instanceof \App\Services\B4\ExportRejected) $body['write_outcome']='NOT_COMMITTED';
            if (in_array($status,[401,419],true)&&$request->hasSession())$body['csrf_token']=$request->session()->token();
            if ($status>=500) Log::warning('B4 request failed', ['request_id'=>$body['request_id'],'error_code'=>$code,'status'=>$status]);
            return response()->json($body,$status)->header('Cache-Control','no-store');
        });
        // Laravel wraps TokenMismatchException as an HTTP 419 before render callbacks run.
        $exceptions->render(function (\Symfony\Component\HttpKernel\Exception\HttpExceptionInterface $e, Request $request) {
            if ($e->getStatusCode() === 419 && ($request->is('api/b3/*') || $request->is('login', 'logout'))) {
                $token = $request->session()->token();
                return response()->json([
                    'success' => false,
                    'error_code' => 'CSRF_TOKEN_MISMATCH',
                    'message' => 'Phiên bảo mật đã thay đổi. Vui lòng thử lại thao tác.',
                    'csrf_token' => $token,
                    'request_id' => $request->attributes->get('b3_request_id'),
                ], 419)->header('X-CSRF-TOKEN', $token)->header('Cache-Control', 'no-store');
            }
        });
        $exceptions->render(function (B3Exception $e, Request $request) {
            if ($request->is('api/b3/*')) {
                Log::warning('B3 business error', [
                    'request_id' => $request->attributes->get('b3_request_id'),
                    'username' => $request->user()?->username,
                    'path' => $request->path(),
                    'error_code' => $e->errorCode,
                    'ke_hoach_id' => $request->input('ke_hoach_id'),
                    'ke_hoach_hang_id' => $request->input('ke_hoach_hang_id'),
                    'group_id' => $request->input('group_id'),
                    'detail_id' => $request->input('detail_id'),
                ]);
                return response()->json(['success'=>false,'error_code'=>$e->errorCode,'message'=>$e->getMessage(),'request_id'=>$request->attributes->get('b3_request_id')], $e->httpStatus);
            }
        });
        $exceptions->render(function (AuthenticationException $e, Request $request) {
            if ($request->is('api/b3/*') || ($request->is('logout') && $request->expectsJson())) {
                return response()->json(['success'=>false,'error_code'=>'AUTH_REQUIRED','message'=>'Phiên đăng nhập đã hết. Vui lòng đăng nhập lại.','csrf_token'=>$request->session()->token()], 401)->header('Cache-Control', 'no-store');
            }
        });
        $exceptions->render(function (\Throwable $e, Request $request) {
            if ($request->is('api/b3/*')) {
                Log::error('B3 unexpected error', [
                    'request_id' => $request->attributes->get('b3_request_id'),
                    'username' => $request->user()?->username,
                    'path' => $request->path(),
                    'ke_hoach_id' => $request->input('ke_hoach_id'),
                    'ke_hoach_hang_id' => $request->input('ke_hoach_hang_id'),
                    'group_id' => $request->input('group_id'),
                    'detail_id' => $request->input('detail_id'),
                    'exception' => $e,
                ]);
                return response()->json(['success'=>false,'error_code'=>'EXECUTION_FAILED','message'=>'Không thể lưu thao tác. Dữ liệu chưa được thay đổi.','request_id'=>$request->attributes->get('b3_request_id')], 500);
            }
        });
    })->create();
