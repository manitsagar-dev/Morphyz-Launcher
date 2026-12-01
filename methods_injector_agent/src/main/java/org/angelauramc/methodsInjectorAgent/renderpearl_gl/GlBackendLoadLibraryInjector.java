package org.angelauramc.methodsInjectorAgent.renderpearl_gl;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

/**
 * Surgical bytecode fixes for MC 26.x RenderPearl backends on Android:
 *
 * <h2>1. GlBackend.loadLibrary() - neutralize glGetError pointer sanity check</h2>
 * <p>{@code if (lwjglGlGetError != SDL_GL_GetProcAddress("glGetError")) throw}
 * fails on Android translation layers when SDL's EGL dispatcher and LWJGL's
 * bound GL shim return distinct wrapper addresses. We keep {@code SDL_GL_LoadLibrary}
 * intact and emit {@code POP2 + DUP2} right before {@code LCMP} so the equality
 * check always passes.</p>
 *
 * <h2>2. GlBackend.createWindow() - renderer-aware SDL_GL_SetAttribute handling</h2>
 * <ul>
 *   <li>Every {@code SDL_GL_SetAttribute(attr, value)} call is logged via a runtime
 *       helper {@link #interceptSetAttribute(int, int)} BEFORE SDL sees it — zero
 *       guesswork on device logs, works whether arguments are constants or computed
 *       locals/expressions, and preserves exact stack depth so StackMapTable frames
 *       never break.</li>
 *   <li>On desktop-GL renderers ({@code opengles3_desktopgl_zink_kopper} using
 *       {@code libEGL_mesa.so}), Mesa Kopper natively exposes desktop OpenGL 4.6
 *       contexts ({@code EGL_OPENGL_API}), so MAJOR/MINOR/PROFILE_MASK pass through
 *       untouched!</li>
 *   <li>On OpenGL ES renderers ({@code opengles_mobileglues}, {@code opengles2},
 *       {@code opengles3_ltw}, {@code opengles_system_gles}), Android's EGL only
 *       exposes OpenGL ES, and {@code SDL_GL_CONTEXT_FORWARD_COMPATIBLE_FLAG} (0x2)
 *       in attribute 19 ({@code SDL_GL_CONTEXT_FLAGS}) causes Adreno {@code eglCreateContext}
 *       to fail with {@code EGL_BAD_ATTRIBUTE} (0x3004). {@link #interceptSetAttribute}
 *       rewrites MAJOR(17)->3, MINOR(18)->2, PROFILE_MASK(20)->ES(4), and clears
 *       {@code FORWARD_COMPATIBLE_FLAG} (~0x2) from FLAGS(19)!</li>
 * </ul>
 *
 * <h2>3. VulkanBackend.loadLibrary() - neutralize vkGetInstanceProcAddr pointer mismatch</h2>
 * <p>Same {@code POP2 + DUP2} before {@code LCMP} after {@code SDL_Vulkan_GetVkGetInstanceProcAddr}
 * so Turnip / namespace-isolated Vulkan loaders never trip MC's pointer equality check.</p>
 */
public class GlBackendLoadLibraryInjector {

    private static final String GL_TARGET_CLASS = "com/mojang/renderpearl/backend/opengl/GlBackend";
    private static final String VK_TARGET_CLASS = "com/mojang/renderpearl/backend/vulkan/VulkanBackend";
    private static final String HELPER_INTERNAL = "org/angelauramc/methodsInjectorAgent/renderpearl_gl/GlBackendLoadLibraryInjector";

    private static final String METHOD_LOAD_LIBRARY = "loadLibrary";
    private static final String METHOD_CREATE_WINDOW = "createWindow";

    private static final String SDL_VIDEO_OWNER = "org/lwjgl/sdl/SDLVideo";
    private static final String SDL_VULKAN_OWNER = "org/lwjgl/sdl/SDLVulkan";
    private static final String SDL_GET_PROC = "SDL_GL_GetProcAddress";
    private static final String SDL_SET_ATTR = "SDL_GL_SetAttribute";
    private static final String SDL_SET_ATTR_DESC = "(II)Z";
    private static final String SDL_VK_GET_PROC = "SDL_Vulkan_GetVkGetInstanceProcAddr";

    /** SDL_GLattr constants (SDL3 SDL_video.h). */
    public static final int SDL_GL_CONTEXT_MAJOR_VERSION = 17;
    public static final int SDL_GL_CONTEXT_MINOR_VERSION = 18;
    public static final int SDL_GL_CONTEXT_FLAGS = 19;
    public static final int SDL_GL_CONTEXT_PROFILE_MASK = 20;

    /** SDL_GLProfile constants. */
    public static final int SDL_GL_CONTEXT_PROFILE_CORE = 0x0001;
    public static final int SDL_GL_CONTEXT_PROFILE_COMPATIBILITY = 0x0002;
    public static final int SDL_GL_CONTEXT_PROFILE_ES = 0x0004;

    /** SDL_GLContextFlag constants. */
    public static final int SDL_GL_CONTEXT_DEBUG_FLAG = 0x0001;
    public static final int SDL_GL_CONTEXT_FORWARD_COMPATIBLE_FLAG = 0x0002;
    public static final int SDL_GL_CONTEXT_ROBUST_ACCESS_FLAG = 0x0004;
    public static final int SDL_GL_CONTEXT_RESET_ISOLATION_FLAG = 0x0008;

    public static void premain(String args, Instrumentation inst) {
        try {
            inst.addTransformer(new ClassFileTransformer() {
                @Override
                public byte[] transform(ClassLoader loader, String name, Class<?> classBeingRedefined,
                                        ProtectionDomain protectionDomain, byte[] classfileBuffer) {
                    if (classfileBuffer == null || name == null) {
                        return null;
                    }
                    if (GL_TARGET_CLASS.equals(name)) {
                        return patchGlBackend(classfileBuffer);
                    }
                    if (VK_TARGET_CLASS.equals(name)) {
                        return patchVulkanBackend(classfileBuffer);
                    }
                    return null;
                }
            });
        } catch (Throwable t) {
            log("Could not register RenderPearl transformer: " + t);
        }
    }

    private static byte[] patchGlBackend(byte[] classfileBuffer) {
        try {
            ClassReader cr = new ClassReader(classfileBuffer);
            ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_MAXS);
            GlBackendPatch visitor = new GlBackendPatch(cw);
            cr.accept(visitor, 0);
            if (!visitor.loadLibraryPatched && !visitor.createWindowPatched) {
                log("GlBackend patterns not found - patch not applied");
                return null;
            }
            if (visitor.loadLibraryPatched) {
                log("Neutralized GlBackend.loadLibrary() glGetError sanity check");
            }
            if (visitor.createWindowPatched) {
                log("Hooked GlBackend.createWindow() SDL_GL_SetAttribute calls (renderer="
                        + currentRenderer() + ", desktopGl=" + isDesktopGlRenderer() + ")");
            }
            return cw.toByteArray();
        } catch (Throwable t) {
            log("Failed to patch GlBackend: " + t);
            return null;
        }
    }

    private static byte[] patchVulkanBackend(byte[] classfileBuffer) {
        try {
            ClassReader cr = new ClassReader(classfileBuffer);
            ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_MAXS);
            VulkanBackendPatch visitor = new VulkanBackendPatch(cw);
            cr.accept(visitor, 0);
            if (!visitor.patched) {
                return null;
            }
            log("Neutralized VulkanBackend.loadLibrary() vkGetInstanceProcAddr mismatch check");
            return cw.toByteArray();
        } catch (Throwable t) {
            log("Failed to patch VulkanBackend: " + t);
            return null;
        }
    }

    private static String currentRenderer() {
        String r = System.getenv("AMETHYST_RENDERER");
        if (r == null || r.isEmpty()) {
            r = System.getenv("MORPHYZ_RENDERER");
        }
        return r == null ? "" : r;
    }

    private static boolean isDesktopGlRenderer() {
        String r = currentRenderer();
        // Mesa Kopper (libEGL_mesa.so) and OSMesa Zink provide genuine desktop OpenGL contexts.
        // Only hijack attributes to ES 3.2 when running on an Android GLES-backed renderer
        // unless MORPHYZ_FORCE_GLES_CONTEXT=1 is explicitly set.
        if ("1".equals(System.getenv("MORPHYZ_FORCE_GLES_CONTEXT"))) {
            return false;
        }
        return r.contains("desktopgl") || "vulkan_zink".equals(r);
    }

    /**
     * Runtime replacement for {@code SDLVideo.SDL_GL_SetAttribute(attr, value)}.
     * Because the agent JAR is on the system/app classloader, MC's KnotClassLoader
     * delegates directly here with zero reflection overhead.
     */
    public static boolean interceptSetAttribute(int attr, int value) {
        int newValue = value;
        boolean desktopGl = isDesktopGlRenderer();
        if (!desktopGl) {
            switch (attr) {
                case SDL_GL_CONTEXT_MAJOR_VERSION:
                    newValue = 3;
                    break;
                case SDL_GL_CONTEXT_MINOR_VERSION:
                    newValue = 2;
                    break;
                case SDL_GL_CONTEXT_FLAGS:
                    // Adreno & Mali EGL reject EGL_CONTEXT_OPENGL_FORWARD_COMPATIBLE_BIT_KHR (0x2)
                    // on OpenGL ES contexts with EGL_BAD_ATTRIBUTE (0x3004). Strip it while
                    // preserving DEBUG (0x1) / ROBUST (0x4) unless MORPHYZ_ZERO_GL_FLAGS=1.
                    if ("1".equals(System.getenv("MORPHYZ_ZERO_GL_FLAGS"))) {
                        newValue = 0;
                    } else {
                        newValue = value & ~SDL_GL_CONTEXT_FORWARD_COMPATIBLE_FLAG;
                    }
                    break;
                case SDL_GL_CONTEXT_PROFILE_MASK:
                    if (value != SDL_GL_CONTEXT_PROFILE_ES) {
                        newValue = SDL_GL_CONTEXT_PROFILE_ES;
                    }
                    break;
                default:
                    break;
            }
        }
        if (newValue != value) {
            log("SDL_GL_SetAttribute(" + attrName(attr) + "=" + attr + ", orig=" + value
                    + " [0x" + Integer.toHexString(value) + "] -> patched=" + newValue
                    + " [0x" + Integer.toHexString(newValue) + "])");
        } else {
            log("SDL_GL_SetAttribute(" + attrName(attr) + "=" + attr + ", val=" + value
                    + " [0x" + Integer.toHexString(value) + "])");
        }
        return org.lwjgl.sdl.SDLVideo.SDL_GL_SetAttribute(attr, newValue);
    }

    private static String attrName(int attr) {
        switch (attr) {
            case 0: return "RED_SIZE";
            case 1: return "GREEN_SIZE";
            case 2: return "BLUE_SIZE";
            case 3: return "ALPHA_SIZE";
            case 5: return "DOUBLEBUFFER";
            case 6: return "DEPTH_SIZE";
            case 7: return "STENCIL_SIZE";
            case 17: return "CONTEXT_MAJOR_VERSION";
            case 18: return "CONTEXT_MINOR_VERSION";
            case 19: return "CONTEXT_FLAGS";
            case 20: return "CONTEXT_PROFILE_MASK";
            case 21: return "SHARE_WITH_CURRENT_CONTEXT";
            case 22: return "FRAMEBUFFER_SRGB_CAPABLE";
            case 24: return "CONTEXT_NO_ERROR";
            default: return "ATTR_" + attr;
        }
    }

    private static void log(String message) {
        try {
            System.out.write(("Morphyz Launcher: " + message + "\n").getBytes("UTF-8"));
            System.out.flush();
        } catch (Exception ignored) {}
    }

    private static class GlBackendPatch extends ClassVisitor {
        boolean loadLibraryPatched = false;
        boolean createWindowPatched = false;

        GlBackendPatch(ClassVisitor cv) {
            super(Opcodes.ASM9, cv);
        }

        @Override
        public MethodVisitor visitMethod(int access, final String name, final String desc,
                                         String signature, String[] exceptions) {
            final MethodVisitor delegate = super.visitMethod(access, name, desc, signature, exceptions);
            if (METHOD_LOAD_LIBRARY.equals(name)) {
                return new PointerCompareNeutralizer(delegate, SDL_VIDEO_OWNER, SDL_GET_PROC) {
                    @Override
                    void onPatched() {
                        loadLibraryPatched = true;
                    }
                };
            }
            if (METHOD_CREATE_WINDOW.equals(name)) {
                return new MethodVisitor(Opcodes.ASM9, delegate) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName,
                                                String descriptor, boolean isInterface) {
                        if (opcode == Opcodes.INVOKESTATIC
                                && SDL_VIDEO_OWNER.equals(owner)
                                && SDL_SET_ATTR.equals(methodName)
                                && SDL_SET_ATTR_DESC.equals(descriptor)) {
                            createWindowPatched = true;
                            delegate.visitMethodInsn(
                                    Opcodes.INVOKESTATIC,
                                    HELPER_INTERNAL,
                                    "interceptSetAttribute",
                                    SDL_SET_ATTR_DESC,
                                    false);
                            return;
                        }
                        delegate.visitMethodInsn(opcode, owner, methodName, descriptor, isInterface);
                    }
                };
            }
            return delegate;
        }
    }

    private static class VulkanBackendPatch extends ClassVisitor {
        boolean patched = false;

        VulkanBackendPatch(ClassVisitor cv) {
            super(Opcodes.ASM9, cv);
        }

        @Override
        public MethodVisitor visitMethod(int access, final String name, final String desc,
                                         String signature, String[] exceptions) {
            final MethodVisitor delegate = super.visitMethod(access, name, desc, signature, exceptions);
            if (METHOD_LOAD_LIBRARY.equals(name)) {
                return new PointerCompareNeutralizer(delegate, SDL_VULKAN_OWNER, SDL_VK_GET_PROC) {
                    @Override
                    void onPatched() {
                        patched = true;
                    }
                };
            }
            return delegate;
        }
    }

    /**
     * Neutralizes {@code if (ptrA != SDL_GetProcAddress(...)) throw} by emitting
     * {@code POP2 + DUP2} immediately before {@code LCMP} when the preceding real
     * instruction was the target static SDL lookup call.
     */
    private abstract static class PointerCompareNeutralizer extends MethodVisitor {
        private final MethodVisitor out;
        private final String targetOwner;
        private final String targetMethod;
        private boolean prevWasTargetCall = false;

        PointerCompareNeutralizer(MethodVisitor delegate, String targetOwner, String targetMethod) {
            super(Opcodes.ASM9, delegate);
            this.out = delegate;
            this.targetOwner = targetOwner;
            this.targetMethod = targetMethod;
        }

        abstract void onPatched();

        private void realInsn() {
            prevWasTargetCall = false;
        }

        @Override
        public void visitInsn(int opcode) {
            if (opcode == Opcodes.LCMP && prevWasTargetCall) {
                out.visitInsn(Opcodes.POP2);
                out.visitInsn(Opcodes.DUP2);
                onPatched();
                prevWasTargetCall = false;
                out.visitInsn(opcode);
                return;
            }
            if (opcode != Opcodes.LCMP) {
                realInsn();
            }
            out.visitInsn(opcode);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String methodName,
                                    String descriptor, boolean isInterface) {
            prevWasTargetCall = opcode == Opcodes.INVOKESTATIC
                    && targetOwner.equals(owner) && targetMethod.equals(methodName);
            out.visitMethodInsn(opcode, owner, methodName, descriptor, isInterface);
        }

        @Override
        public void visitVarInsn(int opcode, int var) {
            realInsn();
            out.visitVarInsn(opcode, var);
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            realInsn();
            out.visitTypeInsn(opcode, type);
        }

        @Override
        public void visitFieldInsn(int opcode, String owner, String fieldName, String descriptor) {
            realInsn();
            out.visitFieldInsn(opcode, owner, fieldName, descriptor);
        }

        @Override
        public void visitIincInsn(int varIndex, int increment) {
            realInsn();
            out.visitIincInsn(varIndex, increment);
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) {
            realInsn();
            out.visitJumpInsn(opcode, label);
        }

        @Override
        public void visitLdcInsn(Object value) {
            realInsn();
            out.visitLdcInsn(value);
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            realInsn();
            out.visitIntInsn(opcode, operand);
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String descriptor,
                                           org.objectweb.asm.Handle bootstrapMethodHandle,
                                           Object... bootstrapMethodArguments) {
            realInsn();
            out.visitInvokeDynamicInsn(name, descriptor, bootstrapMethodHandle, bootstrapMethodArguments);
        }

        @Override
        public void visitTableSwitchInsn(int min, int max, Label dflt, Label... labels) {
            realInsn();
            out.visitTableSwitchInsn(min, max, dflt, labels);
        }

        @Override
        public void visitLookupSwitchInsn(Label dflt, int[] keys, Label[] labels) {
            realInsn();
            out.visitLookupSwitchInsn(dflt, keys, labels);
        }

        @Override
        public void visitMultiANewArrayInsn(String descriptor, int numDimensions) {
            realInsn();
            out.visitMultiANewArrayInsn(descriptor, numDimensions);
        }
    }
}
