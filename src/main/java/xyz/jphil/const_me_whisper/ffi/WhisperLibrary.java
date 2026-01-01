package xyz.jphil.const_me_whisper.ffi;

import xyz.jphil.const_me_whisper.WhisperException;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Low-level FFI bindings to Whisper.dll
 * Provides direct access to C-style exported functions.
 */
public class WhisperLibrary {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup SYMBOL_LOOKUP;
    private static final Arena LIBRARY_ARENA = Arena.ofAuto();

    // Function handles for exported C functions
    private static final MethodHandle initMediaFoundation;
    private static final MethodHandle loadModel;
    private static final MethodHandle setupLogger;
    private static final MethodHandle findLanguageKeyW;
    private static final MethodHandle getSupportedLanguages;
    private static final MethodHandle listGPUs;

    static {
        // Load Whisper.dll
        String dllPath = findWhisperDll();
        System.load(dllPath);
        SYMBOL_LOOKUP = SymbolLookup.loaderLookup();

        try {
            // Load function symbols
            initMediaFoundation = loadFunction("initMediaFoundation",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

            loadModel = loadFunction("loadModel",
                FunctionDescriptor.of(
                    ValueLayout.JAVA_INT,          // HRESULT return
                    ValueLayout.ADDRESS,           // const wchar_t* path
                    ValueLayout.ADDRESS,           // const sModelSetup& setup
                    ValueLayout.ADDRESS,           // const sLoadModelCallbacks* callbacks
                    ValueLayout.ADDRESS            // iModel** pp
                ));

            setupLogger = loadFunction("setupLogger",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

            findLanguageKeyW = loadFunction("findLanguageKeyW",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

            getSupportedLanguages = loadFunction("getSupportedLanguages",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

            listGPUs = loadFunction("listGPUs",
                FunctionDescriptor.of(
                    ValueLayout.JAVA_INT,          // HRESULT return
                    ValueLayout.ADDRESS,           // pfnListAdapters callback
                    ValueLayout.ADDRESS            // void* pv user data
                ));

        } catch (Throwable e) {
            throw new WhisperException("Failed to load Whisper library symbols", e);
        }
    }

    /**
     * Finds Whisper.dll in the system.
     * Looks in: current directory, extracted runtime location, PATH, and common installation locations.
     */
    private static String findWhisperDll() {
        // Try current directory first (for development)
        Path currentDir = Path.of("Whisper.dll");
        if (currentDir.toFile().exists()) {
            System.out.println("Using Whisper.dll from current directory");
            return currentDir.toAbsolutePath().toString();
        }

        // Try runtime extraction location (for deployed JAR)
        try {
            // Import here to avoid circular dependency issues
            Class<?> extractorClass = Class.forName("xyz.jphil.const_me_whisper.runtime.DLLExtractor");
            java.lang.reflect.Method getDLLPath = extractorClass.getMethod("getDLLPath");
            Path extractedDLL = (Path) getDLLPath.invoke(null);

            if (extractedDLL.toFile().exists()) {
                System.out.println("Using extracted Whisper.dll from: " + extractedDLL);
                return extractedDLL.toAbsolutePath().toString();
            }
        } catch (Exception e) {
            // DLLExtractor not available or failed - continue with other search paths
        }

        // Try common locations
        String[] searchPaths = {
            ".",
            "lib",
            "../lib",
            "C:\\Program Files\\Whisper",
            System.getProperty("java.library.path"),
            System.getenv("WHISPER_DLL_PATH")
        };

        for (String searchPath : searchPaths) {
            if (searchPath == null) continue;

            Path dllPath = Path.of(searchPath, "Whisper.dll");
            if (dllPath.toFile().exists()) {
                return dllPath.toAbsolutePath().toString();
            }
        }

        // Fallback - let system loader try
        return "Whisper.dll";
    }

    /**
     * Loads a function from the native library.
     */
    private static MethodHandle loadFunction(String name, FunctionDescriptor descriptor) {
        Optional<MemorySegment> symbol = SYMBOL_LOOKUP.find(name);
        if (symbol.isEmpty()) {
            throw new WhisperException("Function not found in library: " + name, 0);
        }
        return LINKER.downcallHandle(symbol.get(), descriptor);
    }

    /**
     * Initializes Media Foundation subsystem.
     * Must be called before using audio capture or file loading.
     *
     * @return pointer to iMediaFoundation interface
     */
    public static MemorySegment initMediaFoundation() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment ppOut = arena.allocate(ValueLayout.ADDRESS);
            int hr = (int) initMediaFoundation.invoke(ppOut);
            WhisperException.checkHResult(hr, "initMediaFoundation");

            return ppOut.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable e) {
            throw new WhisperException("Failed to initialize Media Foundation", e);
        }
    }

    /**
     * Loads a Whisper model from a GGML binary file.
     *
     * @param modelPath path to .bin model file (e.g., "ggml-medium.bin")
     * @param setup model setup parameters (can be zero-filled for defaults)
     * @param callbacks optional progress callbacks (can be null)
     * @return pointer to iModel interface
     */
    public static MemorySegment loadModel(String modelPath, MemorySegment setup,
                                         MemorySegment callbacks) {
        try (Arena arena = Arena.ofConfined()) {
            // Convert path to wide string (UTF-16)
            MemorySegment pathSegment = StringUtil.allocateUtf16String(arena,modelPath);

            // Output pointer for iModel
            MemorySegment ppModel = arena.allocate(ValueLayout.ADDRESS);

            // Call native function
            int hr = (int) loadModel.invoke(pathSegment, setup,
                callbacks == null ? MemorySegment.NULL : callbacks,
                ppModel);

            WhisperException.checkHResult(hr, "loadModel");

            return ppModel.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable e) {
            throw new WhisperException("Failed to load model: " + modelPath, e);
        }
    }

    /**
     * Converts language name/code to language key.
     *
     * @param language language code (e.g., "en", "de", "fr")
     * @return language key for use in sFullParams
     */
    public static int findLanguageKey(String language) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment langSegment = StringUtil.allocateUtf16String(arena,language);
            return (int) findLanguageKeyW.invoke(langSegment);
        } catch (Throwable e) {
            throw new WhisperException("Failed to find language key: " + language, e);
        }
    }

    /**
     * Sets up the Whisper logging system.
     *
     * @param setup logger setup parameters
     */
    public static void setupLogger(MemorySegment setup) {
        try {
            int hr = (int) setupLogger.invoke(setup);
            WhisperException.checkHResult(hr, "setupLogger");
        } catch (Throwable e) {
            throw new WhisperException("Failed to setup logger", e);
        }
    }

    /**
     * Gets the native linker for creating upcall stubs.
     */
    public static Linker getLinker() {
        return LINKER;
    }

    /**
     * Gets the library arena for long-lived allocations.
     */
    public static Arena getLibraryArena() {
        return LIBRARY_ARENA;
    }

    /**
     * Helper to create a FunctionDescriptor for COM interface methods.
     * COM methods use __stdcall on Windows and return HRESULT.
     */
    public static FunctionDescriptor comMethodDescriptor(MemoryLayout returnLayout,
                                                         MemoryLayout... argLayouts) {
        // On Windows x64, __stdcall is the same as the default calling convention
        // But for COM, we need to account for the implicit 'this' pointer as first arg
        return FunctionDescriptor.of(returnLayout, argLayouts);
    }

    // GPU enumeration support
    private static final ThreadLocal<Consumer<String>> gpuCallbackHolder = new ThreadLocal<>();
    private static final MethodHandle GPU_CALLBACK_HANDLE;

    static {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            GPU_CALLBACK_HANDLE = lookup.findStatic(
                WhisperLibrary.class,
                "gpuCallbackImpl",
                MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class)
            );
        } catch (NoSuchMethodException | IllegalAccessException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /**
     * GPU callback implementation (called from native code).
     * pfnListAdapters: void (__stdcall*)(const wchar_t* name, void* pv)
     */
    private static void gpuCallbackImpl(MemorySegment namePtr, MemorySegment pv) {
        Consumer<String> callback = gpuCallbackHolder.get();
        if (callback != null && !namePtr.equals(MemorySegment.NULL)) {
            // Read UTF-16 string
            MemorySegment reinterpreted = namePtr.reinterpret(Long.MAX_VALUE);
            String gpuName = reinterpreted.getString(0, java.nio.charset.StandardCharsets.UTF_16LE);
            callback.accept(gpuName);
        }
    }

    /**
     * Lists available GPUs on the system.
     *
     * @return list of GPU adapter names
     */
    public static List<String> listGPUs() {
        List<String> gpus = new ArrayList<>();

        try {
            gpuCallbackHolder.set(gpus::add);

            // Create callback upcall stub
            FunctionDescriptor descriptor = FunctionDescriptor.ofVoid(
                ValueLayout.ADDRESS,  // const wchar_t* name
                ValueLayout.ADDRESS   // void* pv
            );

            MemorySegment callbackStub = LINKER.upcallStub(
                GPU_CALLBACK_HANDLE,
                descriptor,
                LIBRARY_ARENA
            );

            // Call native listGPUs function
            int hr = (int) listGPUs.invoke(callbackStub, MemorySegment.NULL);
            WhisperException.checkHResult(hr, "listGPUs");

            return gpus;
        } catch (Throwable e) {
            throw new WhisperException("Failed to list GPUs", e);
        } finally {
            gpuCallbackHolder.remove();
        }
    }

    /**
     * GPU information record.
     */
    public record GPUInfo(String name, int index, boolean isNvidia, boolean isIntel, boolean isAMD) {
        public boolean isDiscrete() {
            return isNvidia || isAMD;
        }
    }

    /**
     * Selects the best GPU for Whisper inference.
     * Preference: NVIDIA > AMD > Intel (discrete GPUs preferred over integrated)
     *
     * @return selected GPU name, or null to use default
     */
    public static String selectBestGPU() {
        List<String> gpus = listGPUs();
        if (gpus.isEmpty()) {
            return null;
        }

        // Convert to GPUInfo with metadata
        List<GPUInfo> gpuInfos = new ArrayList<>();
        for (int i = 0; i < gpus.size(); i++) {
            String name = gpus.get(i);
            String lowerName = name.toLowerCase();
            boolean isNvidia = lowerName.contains("nvidia") || lowerName.contains("geforce") || lowerName.contains("quadro") || lowerName.contains("rtx");
            boolean isIntel = lowerName.contains("intel") || lowerName.contains("uhd") || lowerName.contains("iris");
            boolean isAMD = lowerName.contains("amd") || lowerName.contains("radeon");

            gpuInfos.add(new GPUInfo(name, i, isNvidia, isIntel, isAMD));
        }

        // Selection priority:
        // 1. NVIDIA GPUs (best performance for compute)
        // 2. AMD discrete GPUs
        // 3. Intel discrete GPUs
        // 4. Any other GPU
        // 5. Default (null)

        // Try NVIDIA first
        for (GPUInfo gpu : gpuInfos) {
            if (gpu.isNvidia) {
                System.out.println("Selected GPU: " + gpu.name + " (NVIDIA - best for AI workloads)");
                return gpu.name;
            }
        }

        // Try AMD discrete
        for (GPUInfo gpu : gpuInfos) {
            if (gpu.isAMD && !gpu.isIntel) {
                System.out.println("Selected GPU: " + gpu.name + " (AMD discrete)");
                return gpu.name;
            }
        }

        // Try any discrete (non-Intel)
        for (GPUInfo gpu : gpuInfos) {
            if (!gpu.isIntel) {
                System.out.println("Selected GPU: " + gpu.name + " (discrete GPU)");
                return gpu.name;
            }
        }

        // Fallback to first GPU (likely Intel integrated)
        System.out.println("Selected GPU: " + gpuInfos.get(0).name + " (default)");
        return gpuInfos.get(0).name;
    }
}
