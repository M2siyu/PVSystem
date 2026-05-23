package com.pvsystem.util;

import com.pvsystem.config.PvMonitorProperties;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.hardware.NetworkIF;
import oshi.software.os.FileSystem;
import oshi.software.os.OSFileStore;
import oshi.software.os.OperatingSystem;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本机资源实时采样：CPU/内存/磁盘/网络带宽来自 OSHI；GPU 来自 nvidia-smi（若可用）；
 * 丢包率来自周期性 ping 探测目标主机。
 */
public final class HostMetrics {

    private static final SystemInfo SYSTEM_INFO = new SystemInfo();
    private static final HardwareAbstractionLayer HAL = SYSTEM_INFO.getHardware();
    private static final OperatingSystem OS = SYSTEM_INFO.getOperatingSystem();

    private static volatile PvMonitorProperties properties = new PvMonitorProperties();

    private static long[] prevCpuTicks;
    private static long prevNetBytes = -1L;
    private static long prevNetSampleMs;

    private static volatile double cachedPacketLoss = 0.0;
    private static volatile long lastPacketLossProbeMs;
    private static final AtomicBoolean packetLossProbeRunning = new AtomicBoolean(false);

    private static volatile double cachedGpuUsage = 0.0;
    private static volatile double cachedGpuLoad = 0.0;
    private static volatile boolean cachedGpuAvailable = false;
    private static volatile long lastGpuProbeMs;

    private static final ExecutorService PROBE_EXEC = Executors.newSingleThreadExecutor(new DaemonThreadFactory("host-metrics-probe"));

    private static final Pattern WIN_LOSS_PCT = Pattern.compile("\\((\\d+(?:\\.\\d+)?)%\\s*loss\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNIX_LOSS_PCT = Pattern.compile("(\\d+(?:\\.\\d+)?)%\\s*packet loss", Pattern.CASE_INSENSITIVE);

    private HostMetrics() {
    }

    public static void configure(PvMonitorProperties props) {
        if (props != null) {
            properties = props;
        }
    }

    /** 启动后预采样 CPU 节拍并触发一次丢包探测。 */
    public static void warmupProbes() {
        CentralProcessor processor = HAL.getProcessor();
        prevCpuTicks = processor.getSystemCpuLoadTicks();
        lastPacketLossProbeMs = 0;
        refreshPacketLossAsync();
    }

    public static Map<String, Object> snapshot() {
        Map<String, Object> status = new HashMap<>();
        Instant now = Instant.now();
        status.put("sampledAt", now.toString());

        CentralProcessor processor = HAL.getProcessor();
        long[] ticks = processor.getSystemCpuLoadTicks();
        double cpu;
        if (prevCpuTicks != null) {
            cpu = round2(processor.getSystemCpuLoadBetweenTicks(prevCpuTicks) * 100.0);
        } else {
            cpu = round2(safeCpuPercent(processor));
        }
        prevCpuTicks = ticks;
        status.put("cpuUsage", Math.min(100.0, Math.max(0.0, cpu)));

        GlobalMemory mem = HAL.getMemory();
        long total = mem.getTotal();
        long available = mem.getAvailable();
        double memoryPct = 0.0;
        if (total > 0) {
            memoryPct = round2(100.0 * (total - available) / (double) total);
        }
        status.put("memoryUsage", memoryPct);
        status.put("memoryTotalGb", round2(total / (1024.0 * 1024.0 * 1024.0)));
        status.put("memoryUsedGb", round2((total - available) / (1024.0 * 1024.0 * 1024.0)));

        status.put("diskUsage", round2(aggregateDiskUsagePercent()));

        double bandwidthMbps = sampleNetworkBandwidthMbps();
        status.put("networkBandwidth", bandwidthMbps);

        refreshPacketLossAsync();
        status.put("packetLossRate", round2(cachedPacketLoss));

        GpuSample gpu = sampleGpu();
        status.put("gpuUsage", gpu.usage);
        status.put("gpuLoad", gpu.load);
        status.put("gpuAvailable", gpu.available);

        status.put("metricsSource", "oshi-os-sampling");
        return status;
    }

    private static double safeCpuPercent(CentralProcessor processor) {
        try {
            if (ManagementFactoryOs.isSunOsBean()) {
                com.sun.management.OperatingSystemMXBean sun = ManagementFactoryOs.sunBean();
                double load = sun.getSystemCpuLoad();
                if (load >= 0) {
                    return load * 100.0;
                }
            }
        } catch (Throwable ignored) {
            /* fallback below */
        }
        double avg = processor.getSystemLoadAverage(1)[0];
        int cores = processor.getLogicalProcessorCount();
        if (avg >= 0 && cores > 0) {
            return Math.min(100.0, avg * 100.0 / cores);
        }
        return 0.0;
    }

    private static double aggregateDiskUsagePercent() {
        FileSystem fs = OS.getFileSystem();
        List<OSFileStore> stores = fs.getFileStores();
        long used = 0;
        long total = 0;
        for (OSFileStore store : stores) {
            long t = store.getTotalSpace();
            long u = store.getUsableSpace();
            if (t <= 0) {
                continue;
            }
            used += (t - u);
            total += t;
        }
        if (total <= 0) {
            File[] roots = File.listRoots();
            if (roots != null && roots.length > 0) {
                File r = roots[0];
                long t = r.getTotalSpace();
                long free = r.getFreeSpace();
                if (t > 0) {
                    return round2(100.0 * (t - free) / (double) t);
                }
            }
            return 0.0;
        }
        return round2(100.0 * used / (double) total);
    }

    private static double sampleNetworkBandwidthMbps() {
        long bytes = 0;
        // false：排除环回与无硬件地址的虚拟网卡（OSHI 6.4+ 无 isLoopback()）
        for (NetworkIF net : HAL.getNetworkIFs(false)) {
            if (net == null || !net.updateAttributes()) {
                continue;
            }
            bytes += net.getBytesRecv() + net.getBytesSent();
        }
        long now = System.currentTimeMillis();
        double mbps = 0.0;
        if (prevNetBytes >= 0 && prevNetSampleMs > 0 && now > prevNetSampleMs) {
            long deltaBytes = Math.max(0, bytes - prevNetBytes);
            double seconds = (now - prevNetSampleMs) / 1000.0;
            if (seconds > 0) {
                mbps = (deltaBytes * 8.0) / seconds / 1_000_000.0;
            }
        }
        prevNetBytes = bytes;
        prevNetSampleMs = now;
        return round2(Math.max(0.0, mbps));
    }

    private static void refreshPacketLossAsync() {
        long interval = Math.max(15000L, properties.getPacketLossProbeIntervalMs());
        long now = System.currentTimeMillis();
        if (now - lastPacketLossProbeMs < interval) {
            return;
        }
        if (!packetLossProbeRunning.compareAndSet(false, true)) {
            return;
        }
        String host = properties.getPacketLossPingHost();
        PROBE_EXEC.submit(() -> {
            try {
                cachedPacketLoss = probePacketLoss(host);
                lastPacketLossProbeMs = System.currentTimeMillis();
            } finally {
                packetLossProbeRunning.set(false);
            }
        });
    }

    static double probePacketLoss(String host) {
        if (host == null || host.trim().isEmpty()) {
            return 0.0;
        }
        String target = host.trim();
        boolean windows = isWindows();
        ProcessBuilder pb;
        if (windows) {
            pb = new ProcessBuilder("ping", "-n", "4", "-w", "2000", target);
        } else {
            pb = new ProcessBuilder("ping", "-c", "4", "-W", "2", target);
        }
        pb.redirectErrorStream(true);
        Charset cs = windows ? Charset.defaultCharset() : StandardCharsets.UTF_8;
        try {
            Process p = pb.start();
            boolean finished = p.waitFor(12, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                return 100.0;
            }
            StringBuilder out = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), cs))) {
                String line;
                while ((line = br.readLine()) != null) {
                    out.append(line).append('\n');
                }
            }
            return parsePacketLossPercent(out.toString(), windows);
        } catch (Exception e) {
            return 0.0;
        }
    }

    static double parsePacketLossPercent(String output, boolean windows) {
        if (output == null || output.isEmpty()) {
            return 0.0;
        }
        Matcher m = windows ? WIN_LOSS_PCT.matcher(output) : UNIX_LOSS_PCT.matcher(output);
        if (m.find()) {
            return round2(Double.parseDouble(m.group(1)));
        }
        if (windows && output.toLowerCase(Locale.ROOT).contains("100% loss")) {
            return 100.0;
        }
        return 0.0;
    }

    private static GpuSample sampleGpu() {
        long cacheMs = Math.max(2000L, properties.getGpuProbeCacheMs());
        long now = System.currentTimeMillis();
        if (now - lastGpuProbeMs < cacheMs) {
            return new GpuSample(cachedGpuUsage, cachedGpuLoad, cachedGpuAvailable);
        }
        GpuSample fresh = readGpuFromNvidiaSmi(properties.getNvidiaSmiPath());
        cachedGpuUsage = fresh.usage;
        cachedGpuLoad = fresh.load;
        cachedGpuAvailable = fresh.available;
        lastGpuProbeMs = now;
        return fresh;
    }

    static GpuSample readGpuFromNvidiaSmi(String smiPath) {
        String cmd = (smiPath == null || smiPath.trim().isEmpty()) ? "nvidia-smi" : smiPath.trim();
        ProcessBuilder pb = new ProcessBuilder(
                cmd,
                "--query-gpu=utilization.gpu,utilization.memory",
                "--format=csv,noheader,nounits"
        );
        pb.redirectErrorStream(true);
        try {
            Process p = pb.start();
            boolean finished = p.waitFor(5, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                return GpuSample.unavailable();
            }
            if (p.exitValue() != 0) {
                return GpuSample.unavailable();
            }
            String line;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                line = br.readLine();
            }
            if (line == null || line.trim().isEmpty()) {
                return GpuSample.unavailable();
            }
            String[] parts = line.split(",");
            double usage = parts.length > 0 ? parseGpuField(parts[0]) : 0.0;
            double load = parts.length > 1 ? parseGpuField(parts[1]) : usage;
            return new GpuSample(round2(usage), round2(load), true);
        } catch (Exception e) {
            return GpuSample.unavailable();
        }
    }

    private static double parseGpuField(String raw) {
        String s = raw.trim().replace("%", "");
        try {
            return Math.min(100.0, Math.max(0.0, Double.parseDouble(s)));
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("win");
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    static final class GpuSample {
        final double usage;
        final double load;
        final boolean available;

        GpuSample(double usage, double load, boolean available) {
            this.usage = usage;
            this.load = load;
            this.available = available;
        }

        static GpuSample unavailable() {
            return new GpuSample(0.0, 0.0, false);
        }
    }

    /** 隔离对 com.sun.management / ManagementFactory 的引用，便于单测。 */
    static final class ManagementFactoryOs {
        private ManagementFactoryOs() {
        }

        static boolean isSunOsBean() {
            return java.lang.management.ManagementFactory.getOperatingSystemMXBean()
                    instanceof com.sun.management.OperatingSystemMXBean;
        }

        static com.sun.management.OperatingSystemMXBean sunBean() {
            return (com.sun.management.OperatingSystemMXBean)
                    java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        }
    }

    private static final class DaemonThreadFactory implements ThreadFactory {
        private final String prefix;

        DaemonThreadFactory(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, prefix);
            t.setDaemon(true);
            return t;
        }
    }
}
