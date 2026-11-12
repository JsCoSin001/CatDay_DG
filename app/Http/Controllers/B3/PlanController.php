<?php

namespace App\Http\Controllers\B3;

use App\Http\Controllers\Controller;
use App\Repositories\B3\PlanRepository;
use App\Repositories\B3\WorklistPageRepository;
use App\Services\B3\PlanWorklistService;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class PlanController extends Controller
{
    public function __construct(
        private PlanRepository $plans,
        private PlanWorklistService $worklist,
        private WorklistPageRepository $pages,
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
            return $this->page($request, $userId, $id);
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
            return $this->page($request, $userId, null);
        }
        $plans = $this->plans->activePlans($userId);
        $states = $this->plans->loadPlanStates(array_column($plans, 'id'), $userId);
        $rows = [];
        foreach ($states as $state) {
            $rows = array_merge($rows, $this->worklist->project($state));
        }
        return response()->json(['success' => true, 'rows' => $rows]);
    }

    private function page(Request $request, int $userId, ?int $planId): JsonResponse
    {
        $input = $request->validate(['section' => 'required|in:pending,completed', 'page' => 'sometimes|integer|min:1']);
        return response()->json([
            'success' => true,
            ...$this->pages->page($userId, $planId, $input['section'], (int) ($input['page'] ?? 1)),
        ]);
    }
}
