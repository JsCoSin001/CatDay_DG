<?php
namespace App\Services\B4;
use Illuminate\Support\Facades\DB;
use App\Support\B3\B3Exception;
final class ExportAccess
{
    public function __construct(private ?\PDO $pdo=null){}
    private function rows(string $sql,array $p=[]):array{$q=($this->pdo??DB::connection()->getPdo())->prepare($sql);$q->execute($p);return $q->fetchAll(\PDO::FETCH_ASSOC);}
    public function allowed(int $userId): bool {return $this->username($userId)!==null;}
    public function username(int $userId): ?string
    {
        if(count($this->rows("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('roles','user_roles')"))!==2)return null;
        $r=$this->rows("SELECT u.username FROM users u JOIN user_roles ur ON ur.user_id=u.user_id JOIN roles r ON r.role_id=ur.role_id WHERE u.user_id=? AND u.is_active=1 AND r.role_name IN ('Admin','Wh') LIMIT 1",[$userId])[0]??null;
        return is_string($r['username']??null)&&trim($r['username'])!==''?$r['username']:null;
    }
    public function assertAllowed(int $userId): void
    {if (!$this->allowed($userId)) throw B3Exception::make('EXPORT_FORBIDDEN','Không có quyền xác nhận xuất kho.',403);}
}
