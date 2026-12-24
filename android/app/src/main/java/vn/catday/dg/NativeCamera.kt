package vn.catday.dg

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable fun NativeCamera(modifier:Modifier,onScan:(String)->Unit){
    val ctx=LocalContext.current;val owner=LocalLifecycleOwner.current
    // COMPATIBLE + clipToBounds: hình camera không tràn ra ngoài khung, che ô bên cạnh. Chỉ đổi cách hiển thị, không đổi giải mã.
    val preview=remember{PreviewView(ctx).apply{implementationMode=PreviewView.ImplementationMode.COMPATIBLE}}
    val current by rememberUpdatedState(onScan)
    var error by remember{mutableStateOf("")}
    DisposableEffect(owner){
        val active=AtomicBoolean(true);val done=AtomicBoolean(false);val executor=Executors.newSingleThreadExecutor()
        val scanner=BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
        val future=ProcessCameraProvider.getInstance(ctx);var provider:ProcessCameraProvider?=null
        val p=Preview.Builder().build();val analysis=ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        analysis.setAnalyzer(executor){image->
            val media=image.image
            if(media==null||!active.get()||done.get())image.close() else {
                try{scanner.process(InputImage.fromMediaImage(media,image.imageInfo.rotationDegrees)).addOnSuccessListener{codes->val raw=codes.firstOrNull{!it.rawValue.isNullOrBlank()}?.rawValue;if(raw!=null&&active.get()&&done.compareAndSet(false,true))current(raw)}.addOnCompleteListener{image.close()}}catch(_:Exception){image.close()}
            }
        }
        future.addListener({if(active.get())try{provider=future.get();p.setSurfaceProvider(preview.surfaceProvider);provider!!.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,p,analysis)}catch(_:Exception){error="Camera không khả dụng. Sử dụng đầu đọc tích hợp."}},ContextCompat.getMainExecutor(ctx))
        onDispose{active.set(false);analysis.clearAnalyzer();provider?.unbind(p,analysis);scanner.close();executor.shutdown()}
    }
    if(error.isBlank())AndroidView(factory={preview},modifier=modifier.clipToBounds())else androidx.compose.material3.Text(error)
}
