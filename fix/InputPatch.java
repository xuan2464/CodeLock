import java.lang.classfile.*;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.file.Files;
import java.nio.file.Path;

/** Adapt the input handlers and state lookup in the published 1.5.1 binary. */
public class InputPatch {
    private static final ClassDesc INPUT = ClassDesc.of("local.codelock.GapInput");
    private static final ClassDesc EDITOR = ClassDesc.of("com.intellij.openapi.editor.Editor");

    public static void main(String[] args) throws Exception {
        Path classes = Path.of(args[0], "local", "codelock");
        patch(classes.resolve("Lock.class"), "step", "track", "prepare");
        patch(classes.resolve("Lock$Type.class"), "execute", "step", "typed");
    }

    private static void patch(Path path, String method, String from, String to) throws Exception {
        ClassFile cf = ClassFile.of();
        var model = cf.parse(path);
        if (method.equals("step")) {
            // Repair the map for all users of Lock.track, including SaveGaps.
            var recover = MethodTypeDesc.ofDescriptor(
                "(Llocal/codelock/Gaps;Lcom/intellij/openapi/editor/Document;)Llocal/codelock/Gaps;");
            model = cf.parse(cf.transformClass(model, ClassTransform.transformingMethodBodies(
                m -> m.methodName().equalsString("track"), (b, e) -> {
                    if (e instanceof ReturnInstruction r && r.opcode() == Opcode.ARETURN) {
                        b.aload(0).invokestatic(INPUT, "recover", recover);
                    }
                    b.with(e);
                })));
        }
        int[] hits = {0};
        byte[] result = cf.transformClass(model, ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString(method), (b, e) -> {
                if (e instanceof InvokeInstruction call && call.opcode() == Opcode.INVOKESTATIC
                        && call.owner().asInternalName().equals("local/codelock/Lock")
                        && call.name().equalsString(from)) {
                    MethodTypeDesc type = call.typeSymbol();
                    if (from.equals("track")) {
                        b.aload(0).iload(1);
                        type = type.insertParameterTypes(1, EDITOR, ClassDesc.ofDescriptor("I"));
                    } else {
                        b.iload(2);
                        type = type.insertParameterTypes(3, ClassDesc.ofDescriptor("C"));
                    }
                    b.invokestatic(INPUT, to, type);
                    hits[0]++;
                } else b.with(e);
            }));
        if (hits[0] != 1) throw new IllegalStateException("Unexpected call count in " + path);
        var errors = cf.verify(result);
        if (!errors.isEmpty()) throw new IllegalStateException(errors.toString());
        Files.write(path, result);
    }
}
