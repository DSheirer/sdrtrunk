/*
 * *****************************************************************************
 * Copyright (C) 2014-2026 Dennis Sheirer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */

package io.github.dsheirer.source.tuner.pluto.libiio;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BOOLEAN;
import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Binding to the Analog Devices libiio library (version 0.x), using the Java Foreign Function and Memory API.
 *
 * libiio isn't bundled with sdrtrunk.  Users install it from Analog Devices (Windows installer, or the PlutoSDR
 * driver package), or from their package manager (libiio0 on Debian/Ubuntu, libiio on Fedora/Arch, homebrew on
 * macOS).  The library location can be set with -Dlibiio.library.path=directory-or-file.
 *
 * Only the libiio 0.x API is supported.  libiio 1.x replaced the context, buffer and attribute functions, so a 1.x
 * library is reported as unsupported instead of being called with the wrong signatures.
 *
 * Note: this binding assumes a 64-bit platform, where size_t, ssize_t and ptrdiff_t are 64-bit values.
 */
public final class LibIio
{
    private static final Logger mLog = LoggerFactory.getLogger(LibIio.class);
    public static final String LIBRARY_PATH_PROPERTY = "libiio.library.path";
    private static final Linker LINKER = Linker.nativeLinker();
    private static final Linker.Option CAPTURE_ERRNO = Linker.Option.captureCallState("errno");
    private static final StructLayout CAPTURE_LAYOUT = Linker.Option.captureStateLayout();
    private static final VarHandle ERRNO = CAPTURE_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("errno"));
    private static final int STRING_ATTRIBUTE_LENGTH = 1024;
    private static final int ERROR_MESSAGE_LENGTH = 256;
    private static final Object LOAD_LOCK = new Object();
    private static LibIio sInstance;
    private static String sLoadError;

    private final String mLocation;
    private final String mVersion;
    private final MethodHandle mStrerror;
    private final MethodHandle mCreateScanContext;
    private final MethodHandle mScanContextGetInfoList;
    private final MethodHandle mContextInfoGetDescription;
    private final MethodHandle mContextInfoGetUri;
    private final MethodHandle mContextInfoListFree;
    private final MethodHandle mScanContextDestroy;
    private final MethodHandle mCreateContextFromUri;
    private final MethodHandle mContextDestroy;
    private final MethodHandle mContextSetTimeout;
    private final MethodHandle mContextGetAttrValue;
    private final MethodHandle mContextFindDevice;
    private final MethodHandle mDeviceFindChannel;
    private final MethodHandle mDeviceSetKernelBuffersCount;
    private final MethodHandle mDeviceCreateBuffer;
    private final MethodHandle mDeviceAttrRead;
    private final MethodHandle mDeviceAttrReadLonglong;
    private final MethodHandle mDeviceAttrWriteLonglong;
    private final MethodHandle mDeviceRegRead;
    private final MethodHandle mDeviceRegWrite;
    private final MethodHandle mChannelEnable;
    private final MethodHandle mChannelDisable;
    private final MethodHandle mChannelAttrRead;
    private final MethodHandle mChannelAttrWrite;
    private final MethodHandle mChannelAttrReadLonglong;
    private final MethodHandle mChannelAttrWriteLonglong;
    private final MethodHandle mChannelAttrReadDouble;
    private final MethodHandle mChannelAttrWriteDouble;
    private final MethodHandle mBufferRefill;
    private final MethodHandle mBufferStart;
    private final MethodHandle mBufferStep;
    private final MethodHandle mBufferCancel;
    private final MethodHandle mBufferDestroy;

    /**
     * Constructs an instance
     * @param lookup for the loaded library
     * @param location of the library, for display
     */
    private LibIio(SymbolLookup lookup, String location) throws IioException
    {
        mLocation = location;

        MethodHandle getVersion = handle(lookup, "iio_library_get_version",
                FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS));
        int major;

        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment majorSegment = arena.allocate(JAVA_INT);
            MemorySegment minorSegment = arena.allocate(JAVA_INT);
            MemorySegment tag = arena.allocate(8);
            getVersion.invokeExact(majorSegment, minorSegment, tag);
            major = majorSegment.get(JAVA_INT, 0);
            String gitTag = tag.getString(0);
            mVersion = major + "." + minorSegment.get(JAVA_INT, 0) + (gitTag.isBlank() ? "" : " (" + gitTag + ")");
        }
        catch(Throwable t)
        {
            throw new IioException("Can't read the libiio version - " + t.getMessage(), t);
        }

        if(!isSupportedVersion(major) || lookup.find("iio_create_context_from_uri").isEmpty())
        {
            throw new IioException("libiio version " + mVersion + " at [" + location + "] isn't supported - install " +
                    "libiio version 0.x (0.25 or 0.26)");
        }

        mStrerror = handle(lookup, "iio_strerror", FunctionDescriptor.ofVoid(JAVA_INT, ADDRESS, JAVA_LONG));
        mCreateScanContext = handle(lookup, "iio_create_scan_context",
                FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT), CAPTURE_ERRNO);
        mScanContextGetInfoList = handle(lookup, "iio_scan_context_get_info_list",
                FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS));
        mContextInfoGetDescription = handle(lookup, "iio_context_info_get_description",
                FunctionDescriptor.of(ADDRESS, ADDRESS));
        mContextInfoGetUri = handle(lookup, "iio_context_info_get_uri", FunctionDescriptor.of(ADDRESS, ADDRESS));
        mContextInfoListFree = handle(lookup, "iio_context_info_list_free", FunctionDescriptor.ofVoid(ADDRESS));
        mScanContextDestroy = handle(lookup, "iio_scan_context_destroy", FunctionDescriptor.ofVoid(ADDRESS));
        mCreateContextFromUri = handle(lookup, "iio_create_context_from_uri",
                FunctionDescriptor.of(ADDRESS, ADDRESS), CAPTURE_ERRNO);
        mContextDestroy = handle(lookup, "iio_context_destroy", FunctionDescriptor.ofVoid(ADDRESS));
        mContextSetTimeout = handle(lookup, "iio_context_set_timeout", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
        mContextGetAttrValue = handle(lookup, "iio_context_get_attr_value",
                FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
        mContextFindDevice = handle(lookup, "iio_context_find_device", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
        mDeviceFindChannel = handle(lookup, "iio_device_find_channel",
                FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_BOOLEAN));
        mDeviceSetKernelBuffersCount = handle(lookup, "iio_device_set_kernel_buffers_count",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
        mDeviceCreateBuffer = handle(lookup, "iio_device_create_buffer",
                FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_LONG, JAVA_BOOLEAN), CAPTURE_ERRNO);
        mDeviceAttrRead = handle(lookup, "iio_device_attr_read",
                FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG));
        mDeviceAttrReadLonglong = handle(lookup, "iio_device_attr_read_longlong",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
        mDeviceAttrWriteLonglong = handle(lookup, "iio_device_attr_write_longlong",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_LONG));
        mDeviceRegRead = handle(lookup, "iio_device_reg_read", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS));
        mDeviceRegWrite = handle(lookup, "iio_device_reg_write", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT));
        mChannelEnable = handle(lookup, "iio_channel_enable", FunctionDescriptor.ofVoid(ADDRESS));
        mChannelDisable = handle(lookup, "iio_channel_disable", FunctionDescriptor.ofVoid(ADDRESS));
        mChannelAttrRead = handle(lookup, "iio_channel_attr_read",
                FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG));
        mChannelAttrWrite = handle(lookup, "iio_channel_attr_write",
                FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS, ADDRESS));
        mChannelAttrReadLonglong = handle(lookup, "iio_channel_attr_read_longlong",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
        mChannelAttrWriteLonglong = handle(lookup, "iio_channel_attr_write_longlong",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_LONG));
        mChannelAttrReadDouble = handle(lookup, "iio_channel_attr_read_double",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
        mChannelAttrWriteDouble = handle(lookup, "iio_channel_attr_write_double",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_DOUBLE));
        mBufferRefill = handle(lookup, "iio_buffer_refill", FunctionDescriptor.of(JAVA_LONG, ADDRESS));
        mBufferStart = handle(lookup, "iio_buffer_start", FunctionDescriptor.of(ADDRESS, ADDRESS));
        mBufferStep = handle(lookup, "iio_buffer_step", FunctionDescriptor.of(JAVA_LONG, ADDRESS));
        mBufferCancel = handle(lookup, "iio_buffer_cancel", FunctionDescriptor.ofVoid(ADDRESS));
        mBufferDestroy = handle(lookup, "iio_buffer_destroy", FunctionDescriptor.ofVoid(ADDRESS));
    }

    /**
     * Indicates if the libiio major version uses the API of this binding.
     */
    static boolean isSupportedVersion(int major)
    {
        return major == 0;
    }

    /**
     * Creates a downcall handle for a libiio function.
     */
    private static MethodHandle handle(SymbolLookup lookup, String name, FunctionDescriptor descriptor,
                                       Linker.Option... options) throws IioException
    {
        MemorySegment symbol = lookup.find(name).orElseThrow(() ->
                new IioException("libiio library doesn't have function [" + name + "] - install libiio version 0.x"));
        return LINKER.downcallHandle(symbol, descriptor, options);
    }

    /**
     * Loads the libiio library, once.
     * @return library
     * @throws IioException if the library isn't installed or isn't a supported version
     */
    public static LibIio get() throws IioException
    {
        synchronized(LOAD_LOCK)
        {
            if(sInstance != null)
            {
                return sInstance;
            }

            if(sLoadError != null)
            {
                throw new IioException(sLoadError);
            }

            List<String> tried = new ArrayList<>();

            for(String candidate: getCandidates(System.getProperty("os.name", ""), System.getProperty(LIBRARY_PATH_PROPERTY),
                    System.getenv("ProgramFiles")))
            {
                SymbolLookup lookup = load(candidate);

                if(lookup == null)
                {
                    tried.add(candidate);
                    continue;
                }

                try
                {
                    sInstance = new LibIio(lookup, candidate);
                    mLog.info("libiio version [" + sInstance.version() + "] loaded from [" + candidate + "]");
                    return sInstance;
                }
                catch(IioException e)
                {
                    sLoadError = e.getMessage();
                    throw e;
                }
            }

            sLoadError = "libiio library isn't installed - PlutoSDR tuners aren't available.  Tried " + tried;
            throw new IioException(sLoadError);
        }
    }

    /**
     * Indicates if the libiio library is installed and is a supported version.
     */
    public static boolean isInstalled()
    {
        try
        {
            get();
            return true;
        }
        catch(IioException e)
        {
            return false;
        }
    }

    /**
     * Loads a library candidate.
     * @param candidate file path, or library name for the operating system's library search
     * @return lookup, or null if it can't be loaded
     */
    private static SymbolLookup load(String candidate)
    {
        try
        {
            Path path = Path.of(candidate);

            if(path.isAbsolute())
            {
                return Files.isRegularFile(path) ? SymbolLookup.libraryLookup(path, Arena.global()) : null;
            }

            return SymbolLookup.libraryLookup(candidate, Arena.global());
        }
        //IllegalArgumentException includes an invalid path, and a library that can't be loaded
        catch(IllegalArgumentException | UnsatisfiedLinkError e)
        {
            return null;
        }
    }

    /**
     * Library files and names to try, in order.
     * @param osName from the os.name property
     * @param configuredPath from the libiio.library.path property, a directory or a file, or null
     * @param programFiles directory on Windows, or null
     * @return candidates
     */
    static List<String> getCandidates(String osName, String configuredPath, String programFiles)
    {
        String os = osName.toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        List<String> candidates = new ArrayList<>();

        if(os.contains("win"))
        {
            names.add("libiio.dll");
        }
        else if(os.contains("mac") || os.contains("darwin"))
        {
            names.add("libiio.dylib");
            names.add("libiio.0.dylib");
            names.add("iio");
        }
        else
        {
            names.add("libiio.so.0");
            names.add("libiio.so");
        }

        if(configuredPath != null && !configuredPath.isBlank())
        {
            Path configured = Path.of(configuredPath.trim()).toAbsolutePath();

            if(Files.isDirectory(configured))
            {
                for(String name: names)
                {
                    candidates.add(configured.resolve(name).toString());
                }
            }
            else
            {
                candidates.add(configured.toString());
            }
        }

        if(os.contains("win"))
        {
            //Operating system search: application directory, System32 and PATH
            candidates.add("libiio.dll");

            if(programFiles != null && !programFiles.isBlank())
            {
                candidates.add(Path.of(programFiles, "libiio", "libiio.dll").toString());
                candidates.add(Path.of(programFiles, "Analog Devices", "libiio", "libiio.dll").toString());
                candidates.add(Path.of(programFiles, "IIO Oscilloscope", "bin", "libiio.dll").toString());
            }
        }
        else if(os.contains("mac") || os.contains("darwin"))
        {
            candidates.add("/Library/Frameworks/iio.framework/iio");
            candidates.add("/opt/homebrew/lib/libiio.dylib");
            candidates.add("/usr/local/lib/libiio.dylib");
            candidates.add("libiio.dylib");
        }
        else
        {
            candidates.add("libiio.so.0");
            candidates.add("libiio.so");
        }

        return candidates;
    }

    /**
     * Library version, such as 0.25 (b6028fd)
     */
    public String version()
    {
        return mVersion;
    }

    /**
     * Location that the library was loaded from
     */
    public String location()
    {
        return mLocation;
    }

    /**
     * Error message for a libiio error code.
     * @param code positive or negative errno value
     */
    public String errorMessage(int code)
    {
        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment message = arena.allocate(ERROR_MESSAGE_LENGTH);
            mStrerror.invokeExact(Math.abs(code), message, (long)ERROR_MESSAGE_LENGTH);
            String text = message.getString(0);
            return text.isBlank() ? "error " + code : text;
        }
        catch(Throwable t)
        {
            return "error " + code;
        }
    }

    /**
     * Creates an exception for a failed call.
     */
    IioException error(String operation, int code)
    {
        return new IioException(operation + " - " + errorMessage(code) + " (" + Math.abs(code) + ")", Math.abs(code));
    }

    /**
     * Rethrows a throwable from a downcall, which is an error in the binding rather than a libiio error.
     */
    static RuntimeException unexpected(Throwable t)
    {
        if(t instanceof RuntimeException runtimeException)
        {
            return runtimeException;
        }

        if(t instanceof Error error)
        {
            throw error;
        }

        return new IllegalStateException("Unexpected libiio call failure", t);
    }

    /**
     * Reads a C string, or null for a null pointer.
     */
    static String string(MemorySegment pointer)
    {
        return pointer == null || pointer.address() == 0 ? null : pointer.reinterpret(Long.MAX_VALUE).getString(0);
    }

    /**
     * Scans for contexts.
     * @param backends to scan, such as "usb", or null for all of the backends that libiio was built with.  Scanning
     * the ip backend uses DNS-SD and can take several seconds.
     * @return contexts found
     * @throws IioException if the scan fails
     */
    public List<IioContextInfo> scan(String backends) throws IioException
    {
        List<IioContextInfo> contexts = new ArrayList<>();

        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment capture = arena.allocate(CAPTURE_LAYOUT);
            MemorySegment backendsSegment = backends != null ? arena.allocateFrom(backends) : MemorySegment.NULL;
            MemorySegment scanContext = (MemorySegment)mCreateScanContext.invokeExact(capture, backendsSegment, 0);

            if(scanContext.address() == 0)
            {
                throw error("Can't create libiio scan context", (int)ERRNO.get(capture, 0L));
            }

            try
            {
                MemorySegment listPointer = arena.allocate(ADDRESS);
                long count = (long)mScanContextGetInfoList.invokeExact(scanContext, listPointer);

                if(count < 0)
                {
                    throw error("Can't scan for libiio contexts", (int)count);
                }

                MemorySegment list = listPointer.get(ADDRESS, 0);

                if(list.address() != 0)
                {
                    try
                    {
                        MemorySegment entries = list.reinterpret(count * ADDRESS.byteSize());

                        for(int x = 0; x < count; x++)
                        {
                            MemorySegment info = entries.getAtIndex(ADDRESS, x);
                            String uri = string((MemorySegment)mContextInfoGetUri.invokeExact(info));
                            String description = string((MemorySegment)mContextInfoGetDescription.invokeExact(info));
                            contexts.add(new IioContextInfo(uri, description));
                        }
                    }
                    finally
                    {
                        mContextInfoListFree.invokeExact(list);
                    }
                }
            }
            finally
            {
                mScanContextDestroy.invokeExact(scanContext);
            }
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }

        return contexts;
    }

    /**
     * Opens a context.  Close it when done.
     * @param uri of the context, such as usb:1.10.5 or ip:192.168.2.1
     * @return context
     * @throws IioException if the context can't be created
     */
    public IioContext open(String uri) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment capture = arena.allocate(CAPTURE_LAYOUT);
            MemorySegment context = (MemorySegment)mCreateContextFromUri.invokeExact(capture, arena.allocateFrom(uri));

            if(context.address() == 0)
            {
                throw error("Can't open libiio context [" + uri + "]", (int)ERRNO.get(capture, 0L));
            }

            return new IioContext(this, context, uri);
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    // ---- Calls used by the context, device, channel and buffer wrappers ----

    void contextDestroy(MemorySegment context)
    {
        try
        {
            mContextDestroy.invokeExact(context);
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    int contextSetTimeout(MemorySegment context, int milliseconds)
    {
        try
        {
            return (int)mContextSetTimeout.invokeExact(context, milliseconds);
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    String contextAttribute(MemorySegment context, String name)
    {
        try(Arena arena = Arena.ofConfined())
        {
            return string((MemorySegment)mContextGetAttrValue.invokeExact(context, arena.allocateFrom(name)));
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    MemorySegment contextFindDevice(MemorySegment context, String name)
    {
        try(Arena arena = Arena.ofConfined())
        {
            return (MemorySegment)mContextFindDevice.invokeExact(context, arena.allocateFrom(name));
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    MemorySegment deviceFindChannel(MemorySegment device, String name, boolean output)
    {
        try(Arena arena = Arena.ofConfined())
        {
            return (MemorySegment)mDeviceFindChannel.invokeExact(device, arena.allocateFrom(name), output);
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    int deviceSetKernelBuffersCount(MemorySegment device, int count)
    {
        try
        {
            return (int)mDeviceSetKernelBuffersCount.invokeExact(device, count);
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    MemorySegment deviceCreateBuffer(MemorySegment device, long samples, String deviceName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment capture = arena.allocate(CAPTURE_LAYOUT);
            MemorySegment buffer = (MemorySegment)mDeviceCreateBuffer.invokeExact(capture, device, samples, false);

            if(buffer.address() == 0)
            {
                throw error("Can't create sample buffer on device [" + deviceName + "]", (int)ERRNO.get(capture, 0L));
            }

            return buffer;
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    String deviceAttrRead(MemorySegment device, String attribute, String deviceName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment value = arena.allocate(STRING_ATTRIBUTE_LENGTH);
            long result = (long)mDeviceAttrRead.invokeExact(device, arena.allocateFrom(attribute), value,
                    (long)STRING_ATTRIBUTE_LENGTH);

            if(result < 0)
            {
                throw error("Can't read [" + deviceName + "] attribute [" + attribute + "]", (int)result);
            }

            return value.getString(0).trim();
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    long deviceAttrReadLong(MemorySegment device, String attribute, String deviceName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment value = arena.allocate(JAVA_LONG);
            int result = (int)mDeviceAttrReadLonglong.invokeExact(device, arena.allocateFrom(attribute), value);

            if(result < 0)
            {
                throw error("Can't read [" + deviceName + "] attribute [" + attribute + "]", result);
            }

            return value.get(JAVA_LONG, 0);
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    void deviceAttrWriteLong(MemorySegment device, String attribute, long value, String deviceName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            int result = (int)mDeviceAttrWriteLonglong.invokeExact(device, arena.allocateFrom(attribute), value);

            if(result < 0)
            {
                throw error("Can't write [" + deviceName + "] attribute [" + attribute + "] value [" + value + "]",
                        result);
            }
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    int deviceRegRead(MemorySegment device, int address, String deviceName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment value = arena.allocate(JAVA_INT);
            int result = (int)mDeviceRegRead.invokeExact(device, address, value);

            if(result < 0)
            {
                throw error("Can't read [" + deviceName + "] register [" + Integer.toHexString(address) + "]", result);
            }

            return value.get(JAVA_INT, 0);
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    void deviceRegWrite(MemorySegment device, int address, int value, String deviceName) throws IioException
    {
        try
        {
            int result = (int)mDeviceRegWrite.invokeExact(device, address, value);

            if(result < 0)
            {
                throw error("Can't write [" + deviceName + "] register [" + Integer.toHexString(address) + "]", result);
            }
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    void channelEnable(MemorySegment channel, boolean enable)
    {
        try
        {
            if(enable)
            {
                mChannelEnable.invokeExact(channel);
            }
            else
            {
                mChannelDisable.invokeExact(channel);
            }
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    String channelAttrRead(MemorySegment channel, String attribute, String channelName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment value = arena.allocate(STRING_ATTRIBUTE_LENGTH);
            long result = (long)mChannelAttrRead.invokeExact(channel, arena.allocateFrom(attribute), value,
                    (long)STRING_ATTRIBUTE_LENGTH);

            if(result < 0)
            {
                throw error("Can't read [" + channelName + "] attribute [" + attribute + "]", (int)result);
            }

            return value.getString(0).trim();
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    void channelAttrWrite(MemorySegment channel, String attribute, String value, String channelName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            long result = (long)mChannelAttrWrite.invokeExact(channel, arena.allocateFrom(attribute),
                    arena.allocateFrom(value));

            if(result < 0)
            {
                throw error("Can't write [" + channelName + "] attribute [" + attribute + "] value [" + value + "]",
                        (int)result);
            }
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    long channelAttrReadLong(MemorySegment channel, String attribute, String channelName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment value = arena.allocate(JAVA_LONG);
            int result = (int)mChannelAttrReadLonglong.invokeExact(channel, arena.allocateFrom(attribute), value);

            if(result < 0)
            {
                throw error("Can't read [" + channelName + "] attribute [" + attribute + "]", result);
            }

            return value.get(JAVA_LONG, 0);
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    void channelAttrWriteLong(MemorySegment channel, String attribute, long value, String channelName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            int result = (int)mChannelAttrWriteLonglong.invokeExact(channel, arena.allocateFrom(attribute), value);

            if(result < 0)
            {
                throw error("Can't write [" + channelName + "] attribute [" + attribute + "] value [" + value + "]",
                        result);
            }
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    double channelAttrReadDouble(MemorySegment channel, String attribute, String channelName) throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            MemorySegment value = arena.allocate(JAVA_DOUBLE);
            int result = (int)mChannelAttrReadDouble.invokeExact(channel, arena.allocateFrom(attribute), value);

            if(result < 0)
            {
                throw error("Can't read [" + channelName + "] attribute [" + attribute + "]", result);
            }

            return value.get(JAVA_DOUBLE, 0);
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    void channelAttrWriteDouble(MemorySegment channel, String attribute, double value, String channelName)
            throws IioException
    {
        try(Arena arena = Arena.ofConfined())
        {
            int result = (int)mChannelAttrWriteDouble.invokeExact(channel, arena.allocateFrom(attribute), value);

            if(result < 0)
            {
                throw error("Can't write [" + channelName + "] attribute [" + attribute + "] value [" + value + "]",
                        result);
            }
        }
        catch(IioException e)
        {
            throw e;
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    long bufferRefill(MemorySegment buffer)
    {
        try
        {
            return (long)mBufferRefill.invokeExact(buffer);
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    MemorySegment bufferStart(MemorySegment buffer)
    {
        try
        {
            return (MemorySegment)mBufferStart.invokeExact(buffer);
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    long bufferStep(MemorySegment buffer)
    {
        try
        {
            return (long)mBufferStep.invokeExact(buffer);
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    void bufferCancel(MemorySegment buffer)
    {
        try
        {
            mBufferCancel.invokeExact(buffer);
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    void bufferDestroy(MemorySegment buffer)
    {
        try
        {
            mBufferDestroy.invokeExact(buffer);
        }
        catch(Throwable t)
        {
            throw unexpected(t);
        }
    }

    /**
     * Little-endian 16-bit sample layout of the IIO buffers
     */
    static final ValueLayout.OfShort SAMPLE_LAYOUT = ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(java.nio.ByteOrder.LITTLE_ENDIAN);
}
