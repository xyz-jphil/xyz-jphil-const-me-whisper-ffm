package xyz.jphil.const_me_whisper.ffi;

import xyz.jphil.const_me_whisper.WhisperException;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

/**
 * Base interface for all COM objects.
 * Provides reference counting and interface querying.
 *
 * All COM interfaces in Whisper inherit from IUnknown.
 * In COM, every interface starts with a vtable pointer.
 * The first 3 methods in every vtable are:
 * 0: QueryInterface
 * 1: AddRef
 * 2: Release
 */
public class IUnknown implements AutoCloseable {

    protected final MemorySegment pointer;
    protected final MemorySegment vtable;
    protected final Arena arena;

    // Method handles for IUnknown methods
    private final MethodHandle addRef;
    private final MethodHandle release;

    /**
     * Wraps a native COM interface pointer.
     *
     * @param pointer pointer to the COM object
     */
    public IUnknown(MemorySegment pointer) {
        if (pointer == null || pointer.equals(MemorySegment.NULL)) {
            throw new IllegalArgumentException("Null COM pointer");
        }

        // Reinterpret pointer to have sufficient size for reading vtable pointer
        // COM objects have at least a vtable pointer (8 bytes on x64)
        this.pointer = pointer.reinterpret(Long.MAX_VALUE);
        this.arena = Arena.ofAuto();

        // Read vtable pointer (first field of the object)
        MemorySegment vtableRaw = this.pointer.get(ValueLayout.ADDRESS, 0);
        // Reinterpret vtable to access method pointers (we need at least 24 bytes for 3 IUnknown methods)
        this.vtable = vtableRaw.reinterpret(Long.MAX_VALUE);

        // Load IUnknown methods from vtable
        // AddRef is at vtable[1], Release is at vtable[2]
        this.addRef = loadVTableMethod(1, FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        this.release = loadVTableMethod(2, FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

        // Increment reference count since we're holding a reference
        addRef();
    }

    /**
     * Loads a method from the vtable.
     *
     * @param index vtable index (0-based)
     * @param descriptor function descriptor
     * @return method handle
     */
    protected MethodHandle loadVTableMethod(int index, FunctionDescriptor descriptor) {
        // Each vtable entry is a pointer (8 bytes on x64)
        MemorySegment methodPtr = vtable.get(ValueLayout.ADDRESS, index * 8L);
        // Reinterpret to have sufficient size for function pointer
        methodPtr = methodPtr.reinterpret(Long.MAX_VALUE);
        return WhisperLibrary.getLinker().downcallHandle(methodPtr, descriptor);
    }

    /**
     * Increments the reference count.
     */
    public int addRef() {
        try {
            return (int) addRef.invoke(pointer);
        } catch (Throwable e) {
            throw new WhisperException("AddRef failed", e);
        }
    }

    /**
     * Decrements the reference count.
     * When count reaches zero, the object is destroyed.
     */
    public int release() {
        try {
            return (int) release.invoke(pointer);
        } catch (Throwable e) {
            throw new WhisperException("Release failed", e);
        }
    }

    /**
     * Gets the raw COM interface pointer.
     */
    public MemorySegment getPointer() {
        return pointer;
    }

    /**
     * Auto-close support - releases the COM reference.
     */
    @Override
    public void close() {
        release();
    }

    @Override
    public String toString() {
        return String.format("%s@%s", getClass().getSimpleName(), pointer);
    }

    /**
     * Helper to call a COM method and check HRESULT.
     */
    protected void checkHResult(int hr, String operation) {
        WhisperException.checkHResult(hr, operation);
    }
}
