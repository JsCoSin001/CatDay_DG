<?php

namespace App\Http\Controllers\B3;

use App\Http\Controllers\Controller;
use App\Repositories\B3\PlanRepository;
use App\Repositories\B3\WorklistPageRepository;
use App\Repositories\KiemKe\KiemKeRepository;
use App\Services\B3\PlanWorklistService;
use App\Services\B4\ExportAccess;
use App\Support\B3\B3Exception;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class PlanController extends Controller
{
    public function __construct(
        private PlanRepository $plans,
        private PlanWorklistService $worklist,
        private WorklistPageRepository $pages,
        private ExportAccess $quyen,
    ) {}

    public function index(Request $request): JsonResponse
    {
        $userId = (int) $request->user()->getAuthIdentifier();
        $search = $request->query('q');
        return response()->json([
            'success' => true,
            'plans' => $request->boolean('include_completed')
                ? $this->plans->activePlans($userId, $search)
                : $this->plans->activeIncompletePlans($userId, $search),
        ]);
    }

    public function worklist(Request $request, int $id): JsonResponse
    {
        $userId = (int) $request->user()->getAuthIdentifier();
        $this->plans->assertOwnedBy($id, $userId);
        if ($request->has('section')) {
            if (!$this->plans->isActive($id, $userId)) {
                return response()->json(['success' => false, 'error_code' => 'PLAN_NOT_ACTIVE', 'message' => 'Kế hoạch không còn hiệu lực.'], 409);
            }
            return $this->page($request, $userId, [$id]);
        }
        $state = $this->plans->loadPlanState($id, $userId);
        if (!$state['plan']) {
            return response()->json(['success' => false, 'error_code' => 'PLAN_NOT_FOUND', 'message' => 'Không tìm thấy kế hoạch.'], 404);
        }
        if (($state['plan']['TrangThai'] ?? null) !== 'ACTIVE') {
            return response()->json(['success' => false, 'error_code' => 'PLAN_NOT_ACTIVE', 'message' => 'Kế hoạch không còn hiệu lực.'], 409);
        }
        return response()->json([
            'success' => true, 'plan' => $state['plan'], 'complete' => $state['complete'],
            'rows' => $this->worklist->project($state),
        ]);
    }

    public function all(Request $request): JsonResponse
    {
        $userId = (int) $request->user()->getAuthIdentifier();
        if ($request->has('section')) {
            // Tab "KH mới" gửi danh sách kế hoạch chưa xem: ke_hoach=12,15.
            $ds = $request->query('ke_hoach');
            return $this->page($request, $userId, $ds === null ? null : array_map('intval', explode(',', $ds)));
        }
        $plans = $this->plans->activePlans($userId);
        $states = $this->plans->loadPlanStates(array_column($plans, 'id'), $userId);
        $rows = [];
        foreach ($states as $state) {
            $rows = array_merge($rows, $this->worklist->project($state));
        }
        return response()->json(['success' => true, 'rows' => $rows]);
    }

    /** App Android hỏi định kỳ; đang kiểm kê thì giữ lại, tắt kiểm kê mới báo. */
    public function chuaNhan(Request $request, KiemKeRepository $kiemKe): JsonResponse
    {
        $dangKiemKe = $kiemKe->coBat() && $kiemKe->dotDangKiem() !== null;
        return response()->json([
            'success' => true,
            'dang_kiem_ke' => $dangKiemKe,
            'gio_bao' => $this->plans->gioBao(),
            'ke_hoach' => $dangKiemKe ? [] : $this->plans->chuaNhan((int) $request->user()->getAuthIdentifier()),
        ]);
    }

    public function daNhan(Request $request, int $id): JsonResponse
    {
        $this->plans->ghiDaNhan($id, (int) $request->user()->getAuthIdentifier());
        return response()->json(['success' => true]);
    }

    /** Danh sách cho ô "Người cắt/lấy". Chỉ Admin, Wh được xem việc của người khác (anh Bill chốt 26/12). */
    public function nguoiCat(Request $request): JsonResponse
    {
        $this->yeuCauXemNguoiKhac($request);
        return response()->json(['success' => true, 'nguoi' => $this->pages->nguoiCat()]);
    }

    private function yeuCauXemNguoiKhac(Request $request): void
    {
        if (!$this->quyen->allowed((int) $request->user()->getAuthIdentifier())) {
            throw B3Exception::make('VIEW_FORBIDDEN', 'Bạn chỉ xem được việc của mình.', 403);
        }
    }

    private function page(Request $request, int $userId, ?array $planIds): JsonResponse
    {
        $input = $request->validate([
            'section' => 'required|in:pending,completed', 'page' => 'sometimes|integer|min:1',
            'so_kh' => 'nullable|string|max:100', 'lot' => 'nullable|string|max:100', 'ngay' => 'nullable|date_format:Y-m-d',
            // Mã người dùng, hoặc "all" là mọi người; bỏ trống là việc của mình.
            'nguoi' => ['nullable', 'regex:/^(all|\d{1,9})$/'],
        ]);
        $nguoi = $input['nguoi'] ?? null;
        $chu = $nguoi === null ? $userId : ($nguoi === 'all' ? null : (int) $nguoi);
        if ($chu !== $userId) {
            $this->yeuCauXemNguoiKhac($request);
        }
        return response()->json([
            'success' => true,
            ...$this->pages->page($chu, $planIds, $input['section'], (int) ($input['page'] ?? 1), $input),
        ]);
    }
}
