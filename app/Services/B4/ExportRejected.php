<?php
namespace App\Services\B4;
use App\Support\B3\B3Exception;
/** Only emitted when this request has not attempted a write. */
final class ExportRejected extends B3Exception
{
    public function __construct(B3Exception $e){parent::__construct($e->errorCode,$e->getMessage(),$e->httpStatus,$e);}
}
