import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.util.zip.*;
import java.nio.file.*;
public class Patch {
 public static void main(String[] a) throws Exception {
  var cf=ClassFile.of();
  var file=Path.of("fix/local/codelock/Composition.class");
  var model=cf.parse(file);
  int[] hits={0,0};
  var bytes=cf.transformClass(model,ClassTransform.transformingMethodBodies((b,e)->{
    if(e instanceof InvokeInstruction i && i.name().equalsString("add") && i.owner().asInternalName().equals("javax/swing/JLayeredPane")){
      b.invokestatic(ClassDesc.of("local.codelock.SingleBar"),"show",MethodTypeDesc.ofDescriptor("(Ljavax/swing/JLayeredPane;Ljava/awt/Component;Ljava/lang/Object;)V"));
      hits[0]++;
    }else{
      // Inlay updates can trigger place() before refresh replaces the old bar.
      if(e instanceof FieldInstruction f && f.opcode()==Opcode.PUTFIELD && f.name().equalsString("bar")){
        b.aload(0).invokevirtual(model.thisClass().asSymbol(),"hideBar",MethodTypeDesc.ofDescriptor("()V"));
        hits[1]++;
      }
      b.with(e);
    }
  }));
  System.out.println(java.util.Arrays.toString(hits)+cf.verify(bytes).toString()); if(hits[0]!=1 || hits[1]!=1 || !cf.verify(bytes).toString().equals(cf.verify(model).toString())) throw new AssertionError();
  Files.write(file,bytes);
  var xml=Path.of("fix/META-INF/plugin.xml");
  Files.writeString(xml,Files.readString(xml).replace("<version>1.5.0</version>","<version>1.5.1</version>"));
 }
}
