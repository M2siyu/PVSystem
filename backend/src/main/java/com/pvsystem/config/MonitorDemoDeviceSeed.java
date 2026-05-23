package com.pvsystem.config;

import com.pvsystem.entity.VideoDevice;
import com.pvsystem.repository.VideoDeviceRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 设备状态监控页演示数据：多台参数各异的摄像机（在线 / 降级 / 离线）。
 * 通过 {@link #DEMO_REMARK} 幂等；心跳调度对演示设备跳过 RTSP 探测（见 {@link com.pvsystem.service.impl.VideoDeviceServiceImpl#deviceHeartbeat}）。
 */
@Component
@Order(45)
public class MonitorDemoDeviceSeed implements ApplicationRunner {

    /** 写入 video_device.remark，用于幂等与识别演示设备 */
    public static final String DEMO_REMARK = "pv-demo-monitor-device";

    private final PvDemoProperties pvDemoProperties;
    private final VideoDeviceRepository videoDeviceRepository;

    public MonitorDemoDeviceSeed(PvDemoProperties pvDemoProperties,
                                 VideoDeviceRepository videoDeviceRepository) {
        this.pvDemoProperties = pvDemoProperties;
        this.videoDeviceRepository = videoDeviceRepository;
    }

    public static boolean isDemoDevice(VideoDevice device) {
        return device != null && DEMO_REMARK.equals(device.getRemark());
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!pvDemoProperties.isMonitorDemoDeviceSeed()) {
            return;
        }
        if (videoDeviceRepository.existsByRemark(DEMO_REMARK)) {
            patchExistingOfflineDemoDevices();
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<VideoDevice> batch = new ArrayList<>();
        batch.add(build(now, "东区全景-01", "全景摄像机", "在线",
                "192.168.10.101", 554, "3840x2160", 25, 94.5, now.minusSeconds(28)));
        batch.add(build(now, "西区走廊-02", "枪机", "在线",
                "192.168.10.102", 554, "1920x1080", 30, 88.2, now.minusSeconds(52)));
        batch.add(build(now, "南门球机-03", "球机", "降级",
                "192.168.10.103", 554, "2560x1440", 14, 52.0, now.minusMinutes(2)));
        batch.add(build(now, "北门枪机-04", "枪机", "降级",
                "192.168.10.104", 554, "1280x720", 18, 68.5, now.minusSeconds(95)));
        batch.add(buildOffline(now, "库房监控-05", "枪机",
                "192.168.10.105", 554, "1920x1080", 25, now.minusDays(2)));
        batch.add(build(now, "楼顶鹰眼-06", "全景摄像机", "在线",
                "192.168.10.106", 554, "4096x2160", 24, 81.0, now.minusSeconds(18)));
        batch.add(build(now, "停车场-07", "球机", "降级",
                "192.168.10.107", 554, "1920x1080", 9, 33.5, now.minusMinutes(4)));
        batch.add(buildOffline(now, "配电房-08", "枪机",
                "192.168.10.108", 554, "1280x720", 20, now.minusDays(1)));
        videoDeviceRepository.saveAll(batch);
    }

    /** 已入库的离线演示设备补全分辨率/帧率，信号强度保持为空（前端不展示）。 */
    private void patchExistingOfflineDemoDevices() {
        for (VideoDevice d : videoDeviceRepository.findAll()) {
            if (!isDemoDevice(d) || !"离线".equals(d.getStatus())) {
                continue;
            }
            boolean changed = false;
            String name = d.getDeviceName() != null ? d.getDeviceName() : "";
            if (name.endsWith("库房监控-05")) {
                if (d.getResolution() == null || d.getResolution().isBlank()) {
                    d.setResolution("1920x1080");
                    changed = true;
                }
                if (d.getFrameRate() == null) {
                    d.setFrameRate(25);
                    changed = true;
                }
            } else if (name.endsWith("配电房-08")) {
                if (d.getResolution() == null || d.getResolution().isBlank()) {
                    d.setResolution("1280x720");
                    changed = true;
                }
                if (d.getFrameRate() == null) {
                    d.setFrameRate(20);
                    changed = true;
                }
            }
            if (d.getSignalStrength() != null) {
                d.setSignalStrength(null);
                changed = true;
            }
            if (changed) {
                d.setUpdateTime(LocalDateTime.now());
                videoDeviceRepository.save(d);
            }
        }
    }

    private static VideoDevice build(LocalDateTime now, String name, String type, String status,
                                   String ip, int port, String resolution, int frameRate,
                                   double signal, LocalDateTime lastHb) {
        VideoDevice d = base(now, name, type, ip, port);
        d.setStatus(status);
        d.setResolution(resolution);
        d.setFrameRate(frameRate);
        d.setSignalStrength(signal);
        d.setLastHeartbeatAt(lastHb);
        return d;
    }

    private static VideoDevice buildOffline(LocalDateTime now, String name, String type,
                                            String ip, int port, String resolution, int frameRate,
                                            LocalDateTime lastHbOrNull) {
        VideoDevice d = base(now, name, type, ip, port);
        d.setStatus("离线");
        d.setResolution(resolution);
        d.setFrameRate(frameRate);
        d.setSignalStrength(null);
        d.setLastHeartbeatAt(lastHbOrNull);
        return d;
    }

    private static VideoDevice base(LocalDateTime now, String name, String type, String ip, int port) {
        VideoDevice d = new VideoDevice();
        d.setDeviceName(name);
        d.setDeviceType(type);
        d.setDeviceIp(ip);
        d.setDevicePort(port);
        d.setProtocolType("RTSP");
        d.setRtspPath("/Streaming/Channels/101");
        d.setUsername("admin");
        d.setPassword("demo123");
        d.setRemark(DEMO_REMARK);
        d.setCreateTime(now);
        d.setUpdateTime(now);
        return d;
    }
}
