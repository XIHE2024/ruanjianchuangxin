import sys
from zipfile import ZipFile

def verify(path):
    with ZipFile(path) as apk:
        assert apk.testzip() is None
        assert not any(n.endswith('.gguf') for n in apk.namelist())
        assert not any(n.endswith(('.p12','.jks','.db','.sqlite3','.dpapi')) for n in apk.namelist())
        for name in ['assets/web/index.html','classes.dex','lib/arm64-v8a/libyitong.so','lib/x86_64/libyitong.so',
                     'assets/ch_PP-OCRv4_det_infer.onnx','assets/ch_PP-OCRv4_rec_infer.onnx']:
            assert apk.getinfo(name).file_size > 0, name

if __name__=='__main__':
    verify(sys.argv[1])
