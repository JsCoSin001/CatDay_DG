<?php
namespace App\Http\Controllers\B3;

use App\Http\Controllers\Controller;
use App\Repositories\B3\OperationLedgerRepository;
use App\Support\B3\B3Transaction;
use Illuminate\Http\Request;
use Illuminate\Support\Str;

/** Read-only confirmation for native clients; does not replay an operation. */
final class MobileOperationController extends Controller
{
    public function __invoke(Request $request, string $token, OperationLedgerRepository $ledger, B3Transaction $tx)
    {
        abort_unless(Str::isUuid($token), 404);
        $data = $request->validate(['ke_hoach_id'=>'required|integer','ke_hoach_hang_id'=>'required|integer','raw_qr'=>'required|string|max:2000']);
        return $tx->run(function () use ($request, $token, $ledger, $data) {
            $op = $ledger->find($token);
            if (!$op) return response()->json(['success'=>true,'operation_status'=>'NOT_FOUND'])->header('Cache-Control','no-store');
            if ((int)$op['NguoiGuiGoc_ID'] !== (int)$request->user()->getAuthIdentifier()
                || (int)$op['KeHoach_ID'] !== (int)$data['ke_hoach_id']
                || (int)$op['KeHoachHang_ID'] !== (int)$data['ke_hoach_hang_id']
                || $op['RawQr'] !== trim($data['raw_qr'])) {
                return response()->json(['success'=>false,'error_code'=>'OPERATION_NOT_FOUND','message'=>'Không tìm thấy giao dịch phù hợp.'],404)->header('Cache-Control','no-store');
            }
            return response()->json(['success'=>true,'operation_status'=>$op['TrangThai']==='HUY'?'CANCELLED':'SAVED','kind'=>$op['Loai']])->header('Cache-Control','no-store');
        });
    }
}
