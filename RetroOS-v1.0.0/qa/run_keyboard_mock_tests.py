import pathlib, sys, zipfile, tempfile, subprocess
source=pathlib.Path(sys.argv[1] if len(sys.argv)>1 else pathlib.Path(__file__).parent.parent)
if source.is_dir(): kb=next(source.rglob('RetroKeyboard.kt')).read_text()
else:
 with zipfile.ZipFile(source) as z: kb=z.read(next(n for n in z.namelist() if n.endswith('/RetroKeyboard.kt'))).decode()
# Test exact original press method; replace Android's fully qualified service cast with fake class.
method=kb[kb.index('    private fun press(key: String)'):kb.rindex('\n}')].replace('android.view.inputmethod.InputMethodManager','InputMethodManager')
pre=r'''
object EditorInfo {const val IME_MASK_ACTION=255;const val IME_ACTION_NONE=1;const val IME_ACTION_UNSPECIFIED=0;const val IME_FLAG_NO_ENTER_ACTION=0x40000000}
class Info(var imeOptions:Int=0)
class KeyEvent(val action:Int,val key:Int){companion object {const val ACTION_DOWN=0;const val ACTION_UP=1;const val KEYCODE_ENTER=66;const val KEYCODE_DEL=67}}
class InputMethodManager {var picked=false;fun showInputMethodPicker(){picked=true}}
class Connection(var content:String="") {var deleteWorks=true;var actionWorks=true;var commitWorks=true;var selection:String?=null;var action:Int?=null;val events=mutableListOf<Int>();fun getSelectedText(f:Int)=selection;fun commitText(s:String,c:Int):Boolean{if(!commitWorks)return false;content=if(selection!=null)content.replace(selection!!,s) else content+s;selection=null;return true};fun deleteSurroundingTextInCodePoints(a:Int,b:Int):Boolean{if(!deleteWorks)return false;if(content.isNotEmpty())content=content.substring(0,content.offsetByCodePoints(content.length,-1));return true};fun performEditorAction(a:Int):Boolean{action=a;return actionWorks};fun sendKeyEvent(e:KeyEvent):Boolean{events.add(e.action);return true}}
class Harness {var shift=false;var symbols=false;var currentInputConnection:Connection?=Connection();var currentInputEditorInfo:Info?=Info();val manager=InputMethodManager();val INPUT_METHOD_SERVICE="input";var rebuilds=0;fun rebuild(){rebuilds++};fun getSystemService(s:String):Any=manager;fun tap(k:String)=press(k)
'''
post=r'''
}
var pass=0;var fail=0
fun test(n:String,f:()->Boolean){try{if(f()){pass++;println("PASS | $n")}else{fail++;println("FAIL | $n")}}catch(e:Throwable){fail++;println("FAIL | $n | ${e.message}")}}
fun main(){
 test("Basic letters and space"){val h=Harness();listOf("a","b","SPACE","c").forEach{h.tap(it)};h.currentInputConnection!!.content=="ab c"}
 test("Shift applies to next character only"){val h=Harness();listOf("⇧","a","b").forEach{h.tap(it)};h.currentInputConnection!!.content=="Ab" && !h.shift}
 test("Symbols switch and input"){val h=Harness();h.tap("123");val before=h.symbols;h.tap("@");h.tap("ABC");before && !h.symbols && h.currentInputConnection!!.content=="@"}
 test("Delete selected text"){val h=Harness();h.currentInputConnection!!.content="hello world";h.currentInputConnection!!.selection="world";h.tap("⌫");h.currentInputConnection!!.content=="hello "}
 test("Unicode codepoint deletion"){val h=Harness();h.currentInputConnection!!.content="a😀";h.tap("⌫");h.currentInputConnection!!.content=="a"}
 test("Enter sends editor action"){val h=Harness();h.currentInputEditorInfo=Info(6);h.tap("ENTER");h.currentInputConnection!!.action==6}
 test("Enter sends key events when no action"){val h=Harness();h.tap("ENTER");h.currentInputConnection!!.events==listOf(0,1)}
 test("Keyboard switch opens picker"){val h=Harness();h.tap("🌐");h.manager.picked}
 test("Missing input connection safely returns"){val h=Harness();h.currentInputConnection=null;h.tap("a");true}
 test("Failed deletion uses key events"){val h=Harness();h.currentInputConnection!!.deleteWorks=false;h.tap("⌫");h.currentInputConnection!!.events==listOf(0,1)}
 test("Failed editor action falls back to enter"){val h=Harness();h.currentInputEditorInfo=Info(6);h.currentInputConnection!!.actionWorks=false;h.tap("ENTER");h.currentInputConnection!!.events==listOf(0,1)}
 test("No-enter-action flag uses key events"){val h=Harness();h.currentInputEditorInfo=Info(6 or EditorInfo.IME_FLAG_NO_ENTER_ACTION);h.tap("ENTER");h.currentInputConnection!!.action==null && h.currentInputConnection!!.events==listOf(0,1)}
 test("Switch keyboard without input connection"){val h=Harness();h.currentInputConnection=null;h.tap("🌐");h.manager.picked}
 test("Failed commit preserves shift"){val h=Harness();h.tap("⇧");h.currentInputConnection!!.commitWorks=false;h.tap("a");h.shift && h.currentInputConnection!!.content==""}
 println("TOTAL | $pass pass | $fail fail | ${pass+fail} executed keyboard logic tests")
 if(fail>0) kotlin.system.exitProcess(1)
}
'''
with tempfile.TemporaryDirectory() as d:
 p=pathlib.Path(d);(p/'Mock.kt').write_text(pre+method+post)
 r=subprocess.run(['kotlinc',str(p/'Mock.kt'),'-nowarn','-include-runtime','-d',str(p/'mock.jar')]);
 if r.returncode: sys.exit(r.returncode)
 sys.exit(subprocess.run(['java','-jar',str(p/'mock.jar')]).returncode)
