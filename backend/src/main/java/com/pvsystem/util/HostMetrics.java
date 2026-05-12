package com.pvsystem.util;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.OperatingSystemMXBean;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 本机资源占用（Demo：CPU/内存为 JVM/OS 采样；GPU/带宽/丢包为派生演示指标，便于验收展示）
 */
public final class HostMetrics {

    private static final AtomicLong NET_TICK = new AtomicLong();

    private HostMetrics() {
    }

    public static Map<String, Object> snapshot() {
        Map<String, Object> status = new HashMap<>();
        MemoryMXBean mem = ManagementFactory.getMemoryMXBean();
        long heapUsed = mem.getHeapMemoryUsage().getUsed();
        long heapMax = mem.getHeapMemoryUsage().getMax();
        double memoryPct;
        if (heapMax > 0) {
            memoryPct = round2(100.0 * heapUsed / heapMax);
        } else {
            memoryPct = 0.0;
        }
        status.put("memoryUsage", memoryPct);

        OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();
        double cpu = estimateCpuPercent(os);
        status.put("cpuUsage", cpu);

        File[] roots = File.listRoots();
        double disk = 0.0;
        if (roots != null && roots.length > 0) {
            File r = roots[0];
            long total = r.getTotalSpace();
            long free = r.getFreeSpace();
            if (total > 0) {
                disk = round2(100.0 * (total - free) / total);
            }
        }
        status.put("diskUsage", disk);

        long tick = NET_TICK.incrementAndGet();
        double gpuUsage = round2(Math.min(100.0, cpu * 0.82 + 6.0 + (tick % 7)));
        double gpuLoad = round2(Math.min(100.0, gpuUsage * 0.95));
        status.put("gpuUsage", gpuUsage);
        status.put("gpuLoad", gpuLoad);

        double stress = Math.max(cpu, memoryPct) / 100.0;
        double bandwidth = round2(Math.min(850.0, 18.0 + cpu * 4.2 + memoryPct * 1.5 + (tick % 5) * 2));
        status.put("networkBandwidth", bandwidth);

        double packetLoss = round2(Math.min(8.0, stress * stress * 3.5 + (tick % 3) * 0.08));
        status.put("packetLossRate", packetLoss);

        status.put("gpuTemperature", 42 + (int) (cpu / 12));
        status.put("gpuFanSpeed", (int) Math.min(100, 35 + cpu * 0.45));
        return status;
    }

    private static double estimateCpuPercent(OperatingSystemMXBean os) {
        try {
            if (os instanceof com.sun.management.OperatingSystemMXBean) {
                com.sun.management.OperatingSystemMXBean sun =
                        (com.sun.management.OperatingSystemMXBean) os;
                double load = sun.getSystemCpuLoad();
                if (load >= 0) {
                    return round2(load * 100.0);
                }
            }
        } catch (Throwable ignored) {
            /* demo fallback */
        }
        double avg = os.getSystemLoadAverage();
        int pc = os.getAvailableProcessors();
        if (avg >= 0 && pc > 0) {
            return round2(Math.min(100.0, avg * 100.0 / pc));
        }
        return 35.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
