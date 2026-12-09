<?php
namespace App\Http\Middleware;

use Closure;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;

class EnsureActiveUser
{
    public function handle(Request $request, Closure $next): Response
    {
        $user=$request->user();
        if(!$user || !(bool)$user->is_active){
            if($user) auth()->logout();
            if($request->is('api/b4/*'))return response()->json(['success'=>false,'error_code'=>'USER_INACTIVE','message'=>'Tài khoản không còn hoạt động.','request_id'=>$request->attributes->get('b3_request_id')],403)->header('Cache-Control','no-store');
            return response()->json(['success'=>false,'error_code'=>'USER_INACTIVE','message'=>'Tài khoản không còn hoạt động.'],403);
        }
        return $next($request);
    }
}
