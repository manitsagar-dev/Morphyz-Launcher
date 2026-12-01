package org.angelauramc.methodsInjectorAgent;

import org.angelauramc.methodsInjectorAgent.crash_report.CrashReportThrowableInjector;
import org.angelauramc.methodsInjectorAgent.renderpearl_gl.GlBackendLoadLibraryInjector;

import java.lang.instrument.Instrumentation;

/**
 * Morphyz Launcher Java Agent entrypoint.
 * Works alongside MioLibPatcher (which handles LWJGL checkHash, Sodium checks, OSHI, ALC10, Veil, etc.).
 * Focuses specifically on MC 26.x RenderPearl OpenGL/Vulkan SDL3 patches and primary CrashReport logging.
 */
public class startInjectors {
    public static void premain(String args, Instrumentation inst) {
        try {
            Class.forName("org.objectweb.asm.ClassReader");
            Class.forName("org.objectweb.asm.ClassVisitor");
            Class.forName("org.objectweb.asm.ClassWriter");
            Class.forName("org.objectweb.asm.MethodVisitor");
            Class.forName("org.objectweb.asm.Opcodes");
            Package asmPackage = org.objectweb.asm.Opcodes.class.getPackage();
            String implVersion = asmPackage != null ? asmPackage.getImplementationVersion() : null;
            if (implVersion == null) implVersion = "not found";
            System.out.println("Morphyz Launcher: methods_injector_agent active (ASM " + implVersion + ")");
            GlBackendLoadLibraryInjector.premain(args, inst);
            CrashReportThrowableInjector.premain(args, inst);
        } catch (Throwable ignored) {
            // Never throw out of premain
        }
    }
}
