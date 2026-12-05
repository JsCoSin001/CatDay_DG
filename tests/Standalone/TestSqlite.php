<?php
/** PDO-compatible test transport; executes real SQLite SQL in a persistent process. */
final class TestSqlite extends PDO
{
    private $proc; private array $pipes=[]; private string $last='0';
    public function __construct(string $file) {
        $this->proc=proc_open(['python3',__DIR__.'/sqlite_bridge.py',$file],[0=>['pipe','r'],1=>['pipe','w'],2=>['file','php://stderr','a']],$this->pipes);
        if(!is_resource($this->proc))throw new RuntimeException('Cannot start Python SQLite');
    }
    public function runSql(string $sql,array $params=[]):array {
        fwrite($this->pipes[0],json_encode(['sql'=>$sql,'params'=>array_values($params)],JSON_THROW_ON_ERROR)."\n");fflush($this->pipes[0]);
        $line=fgets($this->pipes[1]);if($line===false)throw new RuntimeException('SQLite bridge closed');
        $r=json_decode($line,true,512,JSON_THROW_ON_ERROR);if(isset($r['error']))throw new PDOException($r['error']);
        if(isset($r['id']))$this->last=(string)$r['id'];return $r;
    }
    public function prepare(string $query,array $options=[]):PDOStatement|false {return new TestSqliteStatement($this,$query);}
    public function exec(string $statement):int|false {return $this->runSql($statement)['count'];}
    public function lastInsertId(?string $name=null):string|false{return $this->last;}
    public function __destruct(){if(is_resource($this->proc)){fclose($this->pipes[0]);fclose($this->pipes[1]);proc_close($this->proc);}}
}
final class TestSqliteStatement extends PDOStatement
{
    private array $rows=[];
    public function __construct(private TestSqlite $db,private string $sql){}
    public function execute(?array $params=null):bool{$this->rows=$this->db->runSql($this->sql,$params??[])['rows'];return true;}
    public function fetchAll(int $mode=PDO::FETCH_DEFAULT,mixed ...$args):array{return $this->rows;}
}
