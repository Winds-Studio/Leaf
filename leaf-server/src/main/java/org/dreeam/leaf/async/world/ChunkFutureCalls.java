package org.dreeam.leaf.async.world;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.constantpool.MethodRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;

public final class ChunkFutureCalls {
    private static final ClassDesc TARGET = ChunkLoadFuture.class.describeConstable().orElseThrow();
    private static final String DESCRIPTOR = "([Ljava/util/concurrent/CompletableFuture;)Ljava/util/concurrent/CompletableFuture;";

    private ChunkFutureCalls() {}

    // Static combinators bypass CompletableFuture.newIncompleteFuture, even for one input.
    public static byte[] redirect(final byte[] bytes) {
        final ClassFile file = ClassFile.of();
        final ClassModel model = file.parse(bytes);
        for (final PoolEntry entry : model.constantPool()) {
            if (entry instanceof MethodRefEntry method && matches(method)) {
                return file.transformClass(model, ClassTransform.transformingMethodBodies((builder, element) -> {
                    if (element instanceof InvokeInstruction call && call.opcode() == Opcode.INVOKESTATIC
                        && call.method() instanceof MethodRefEntry ref && matches(ref)) {
                        builder.invokestatic(TARGET, call.name().stringValue(), call.typeSymbol());
                    } else {
                        builder.with(element);
                    }
                }));
            }
        }
        return bytes;
    }

    private static boolean matches(final MethodRefEntry method) {
        return (method.name().equalsString("allOf") || method.name().equalsString("anyOf"))
            && method.owner().name().equalsString("java/util/concurrent/CompletableFuture")
            && method.type().equalsString(DESCRIPTOR);
    }
}
