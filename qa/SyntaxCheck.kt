import com.intellij.openapi.util.Disposer
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtPsiFactory
import java.io.File
fun main(args:Array<String>) {
 val disposable=Disposer.newDisposable()
 try {
  val env=KotlinCoreEnvironment.createForProduction(disposable,CompilerConfiguration(),EnvironmentConfigFiles.JVM_CONFIG_FILES)
  val factory=KtPsiFactory(env.project,false)
  var count=0; var errors=0
  for (file in File(args[0]).walkTopDown().filter { it.extension=="kt" || it.extension=="kts" }) {
   count++; val parsed=factory.createFile(file.name,file.readText()); val problems=PsiTreeUtil.collectElementsOfType(parsed,PsiErrorElement::class.java)
   errors+=problems.size; println("${if(problems.isEmpty()) "PASS" else "FAIL"} | ${file.relativeTo(File(args[0]))} | ${problems.size} syntax errors")
   for(p in problems) println("  ${p.errorDescription} at ${p.textOffset}")
  }
  println("TOTAL | $count files parsed | $errors syntax errors"); if(errors>0) kotlin.system.exitProcess(1)
 } finally { Disposer.dispose(disposable) }
}
