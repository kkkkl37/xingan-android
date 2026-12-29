"""Append a second classifier to Google's EfficientNet-Lite0 without duplicating its feature extractor."""
import flatbuffers,zipfile,sys
import numpy as np
from pathlib import Path
import ai_edge_litert.schema_py_generated as fb
from ai_edge_litert.interpreter import Interpreter
root=Path(__file__).resolve().parent
base=Path(sys.argv[1]);out=Path(sys.argv[2])
head=np.load(root/'head.npz')
labels=list(head['groups'])
n=len(labels)
assert n==19 and base.resolve()!=out.resolve()
m=fb.ModelT.InitFromPackedBuf(base.read_bytes())
s=m.subgraphs[0]
assert list(s.outputs)==[165] and list(s.tensors[161].shape)==[1,1280]
assert np.isclose(s.tensors[161].quantization.scale[0],6/255)
m.description=b'XingAn 0.5.0 - modified EfficientNet-Lite0 with a separate Open Images linear head. Two independently normalized label groups.'
def tensor(name,shape,arr=None):
    t=fb.TensorT();t.name=name.encode();t.type=fb.TensorType.FLOAT32;t.shape=list(shape)
    if arr is not None:
        b=fb.BufferT();b.data=np.frombuffer(np.ascontiguousarray(arr,dtype='<f4').tobytes(),dtype=np.uint8)
        t.buffer=len(m.buffers);m.buffers.append(b)
    s.tensors.append(t)
    return len(s.tensors)-1
def op(name,inputs,output,option=None):
    code=fb.OperatorCodeT()
    code.builtinCode=code.deprecatedBuiltinCode=getattr(fb.BuiltinOperator,name)
    code.version=2 if name=='DEQUANTIZE' else 1
    o=fb.OperatorT();o.inputs=inputs;o.outputs=[output];o.opcodeIndex=len(m.operatorCodes)
    if option:
        o.builtinOptions=option;o.builtinOptionsType=getattr(fb.BuiltinOptions,option.__class__.__name__[:-1])
    m.operatorCodes.append(code);s.operators.append(o)
    return output
features=op('DEQUANTIZE',[161],tensor('walk/features',[1,1280]))
weights=tensor('walk/weights',[n,1280],head['w'][:-1].T)
bias=tensor('walk/bias',[n],head['w'][-1])
logits=op('FULLY_CONNECTED',[features,weights,bias],tensor('walk/logits',[1,n]),fb.FullyConnectedOptionsT())
sm=fb.SoftmaxOptionsT();sm.beta=1.
extra=op('SOFTMAX',[logits],tensor('walk/local',[1,n]),sm)
orig=op('DEQUANTIZE',[165],tensor('walk/imagenet',[1,1000]))
cc=fb.ConcatenationOptionsT();cc.axis=1
s.outputs=[op('CONCATENATION',[orig,extra],tensor('walk/scores',[1,1000+n]),cc)]
meta=m.buffers[m.metadata[0].buffer]
meta.data=np.frombuffer(bytes(meta.data).replace(b'1000 labels',b'1019 labels'),dtype=np.uint8)
builder=flatbuffers.Builder(6000000)
builder.Finish(m.Pack(builder),file_identifier=b'TFL3')
out.write_bytes(builder.Output())
with zipfile.ZipFile(base) as org, zipfile.ZipFile(out,'a') as dst:
    f=org.namelist()[0]
    old=org.read(f).decode().splitlines()
    assert len(old)==1000
    dst.writestr(f,'\n'.join(old+['walk/'+x for x in labels])+'\n')
iv=Interpreter(model_path=str(out));iv.allocate_tensors()
old=Interpreter(model_path=str(base),experimental_preserve_all_tensors=True);old.allocate_tensors()
for seed in range(3):
    im=np.random.default_rng(seed).integers(0,256,(1,224,224,3),dtype=np.uint8)
    for obj in (iv,old):
        obj.set_tensor(164,im);obj.invoke()
    vec=iv.get_tensor(iv.get_output_details()[0]['index'])[0]
    np.testing.assert_allclose(vec[:1000],old.get_tensor(165)[0]/256,atol=1e-5)
    a=(old.get_tensor(161)[0].astype('f')+128)*(6/255)
    z=a@head['w'][:-1]+head['w'][-1]
    np.testing.assert_allclose(vec[1000:],np.exp(z)/np.exp(z).sum(),atol=.0001)
print('TFLite outputs checked:',vec.shape)
