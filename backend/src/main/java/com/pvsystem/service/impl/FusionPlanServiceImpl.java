package com.pvsystem.service.impl;

import com.pvsystem.constant.FusionSwitchConstants;
import com.pvsystem.dto.FusionPlanDTO;
import com.pvsystem.dto.FusionPlanOperationLogVO;
import com.pvsystem.dto.FusionSwitchHistoryVO;
import com.pvsystem.dto.FusionSwitchResultDTO;
import com.pvsystem.entity.FusionPlan;
import com.pvsystem.entity.FusionPlanOperationLog;
import com.pvsystem.entity.FusionSwitchHistory;
import com.pvsystem.entity.VideoDevice;
import com.pvsystem.repository.FusionPlanOperationLogRepository;
import com.pvsystem.repository.FusionPlanRepository;
import com.pvsystem.repository.FusionSwitchHistoryRepository;
import com.pvsystem.repository.VideoDeviceRepository;
import com.pvsystem.service.FusionPlanService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class FusionPlanServiceImpl implements FusionPlanService {

    private static final Pattern SIZE_PATTERN = Pattern.compile("^\\d{1,5}[xX]\\d{1,5}$");

    /** 与需求一致：同层 / 跨层 / 多区域 */
    private static final Set<String> FUSION_TYPES = Set.of("同层融合", "跨层融合", "多区域融合");

    private static final Set<String> SEAM_STRATEGIES = Set.of("自动", "手动");

    private static final String MASK_FORMAT_FIXED = "PNG灰度";

    /** 平滑切换过渡时长允许范围（秒），与前端、管理服务约定一致 */
    private static final int SMOOTH_SEC_MIN = 1;
    private static final int SMOOTH_SEC_MAX = 120;

    private final FusionPlanRepository fusionPlanRepository;
    private final FusionSwitchHistoryRepository switchHistoryRepository;
    private final FusionPlanOperationLogRepository operationLogRepository;
    private final VideoDeviceRepository videoDeviceRepository;
    private final TransactionTemplate transactionTemplate;

    public FusionPlanServiceImpl(FusionPlanRepository fusionPlanRepository,
                                 FusionSwitchHistoryRepository switchHistoryRepository,
                                 FusionPlanOperationLogRepository operationLogRepository,
                                 VideoDeviceRepository videoDeviceRepository,
                                 TransactionTemplate transactionTemplate) {
        this.fusionPlanRepository = fusionPlanRepository;
        this.switchHistoryRepository = switchHistoryRepository;
        this.operationLogRepository = operationLogRepository;
        this.videoDeviceRepository = videoDeviceRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @PostConstruct
    public void seedIfEmpty() {
        if (fusionPlanRepository.count() > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        FusionPlan plan1 = new FusionPlan();
        plan1.setPlanName("演示-同层融合方案");
        plan1.setPlanType("同层融合");
        plan1.setCameraIds("1,2");
        plan1.setOutputResolution("3840x2160");
        plan1.setOutputFrameRate(25);
        plan1.setOutputBitrate(8192);
        plan1.setFusionType("同层融合");
        plan1.setSeamStrategy("自动");
        plan1.setMaskImageSize("3840x2160");
        plan1.setMaskImageFormat(MASK_FORMAT_FIXED);
        plan1.setIsActive(1);
        plan1.setEnabled(1);
        plan1.setSwitchMode(1);
        plan1.setSwitchDuration(3);
        plan1.setCreateTime(now);
        plan1.setUpdateTime(now);
        fusionPlanRepository.save(plan1);

        FusionPlan plan2 = new FusionPlan();
        plan2.setPlanName("演示-跨层融合方案");
        plan2.setPlanType("跨层融合");
        plan2.setCameraIds("1,2");
        plan2.setOutputResolution("3840x2160");
        plan2.setOutputFrameRate(25);
        plan2.setOutputBitrate(8192);
        plan2.setFusionType("跨层融合");
        plan2.setSeamStrategy("手动");
        plan2.setMaskImageSize("3840x2160");
        plan2.setMaskImageFormat(MASK_FORMAT_FIXED);
        plan2.setIsActive(0);
        plan2.setEnabled(1);
        plan2.setSwitchMode(0);
        plan2.setSwitchDuration(0);
        plan2.setCreateTime(now);
        plan2.setUpdateTime(now);
        fusionPlanRepository.save(plan2);
    }

    @Override
    public List<FusionPlan> getFusionPlanList(FusionPlanDTO query) {
        return fusionPlanRepository.findAll();
    }

    @Override
    public FusionPlan getFusionPlanById(Long id) {
        return fusionPlanRepository.findById(id).orElse(null);
    }

    @Override
    public FusionPlan getActivePlan() {
        return fusionPlanRepository.findFirstByIsActive(1)
                .filter(FusionPlanServiceImpl::isPlanAvailableForFusionUse)
                .orElse(null);
    }

    @Override
    public List<FusionPlan> listActivatedFusionPlans() {
        return fusionPlanRepository.findAll().stream()
                .filter(FusionPlanServiceImpl::isPlanAvailableForFusionUse)
                .sorted(Comparator.comparing(FusionPlan::getId).reversed())
                .collect(Collectors.toList());
    }

    @Override
    public boolean isPlanAvailableForFusion(FusionPlan plan) {
        return plan != null && isPlanAvailableForFusionUse(plan);
    }

    /**
     * 解析 cameraIds（支持英文/中文逗号）。非空且无法解析为 Long 的片段将抛出 {@link IllegalArgumentException}，与历史校验行为一致。
     */
    @Override
    public List<Long> parseCameraIds(String raw) {
        List<Long> ids = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return ids;
        }
        for (String part : raw.split("[,，]")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                ids.add(Long.parseLong(t));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("摄像机 ID 列表格式无效: " + raw);
            }
        }
        return ids;
    }

    /** 已激活：enabled 为 null 或 1；禁用：enabled 为 0 */
    private static boolean isPlanAvailableForFusionUse(FusionPlan p) {
        return p.getEnabled() == null || p.getEnabled() == 1;
    }

    @Override
    @Transactional
    public void addFusionPlan(FusionPlan plan, String operator) {
        String op = normalizeOperator(operator);
        validateAndNormalize(plan, null);
        LocalDateTime now = LocalDateTime.now();
        plan.setId(null);
        plan.setCreateTime(now);
        plan.setUpdateTime(now);
        if (plan.getIsActive() == null) {
            plan.setIsActive(0);
        }
        if (Integer.valueOf(1).equals(plan.getIsActive())) {
            deactivateAllExcept(null);
        }
        FusionPlan saved = fusionPlanRepository.save(plan);
        appendLog("CREATE", saved.getId(), saved.getPlanName(),
                "新建融合方案，配置校验通过后已持久化保存", op);
    }

    @Override
    @Transactional
    public void updateFusionPlan(FusionPlan plan, String operator) {
        String op = normalizeOperator(operator);
        if (plan.getId() == null) {
            throw new IllegalArgumentException("缺少方案 ID");
        }
        Optional<FusionPlan> opt = fusionPlanRepository.findById(plan.getId());
        if (opt.isEmpty()) {
            throw new IllegalArgumentException("方案不存在");
        }
        FusionPlan merged = opt.get();
        copyIncomingOnto(merged, plan);
        validateAndNormalize(merged, merged.getId());
        if (fusionPlanRepository.existsByPlanNameAndIdNot(merged.getPlanName(), merged.getId())) {
            throw new IllegalArgumentException("方案名称已存在，请使用唯一名称");
        }
        if (plan.getIsActive() != null) {
            if (Integer.valueOf(1).equals(plan.getIsActive())) {
                if (!isPlanAvailableForFusionUse(merged)) {
                    throw new IllegalArgumentException("已禁用的融合方案不能设为已采用方案");
                }
                deactivateAllExcept(merged.getId());
                merged.setIsActive(1);
            } else {
                merged.setIsActive(plan.getIsActive());
            }
        }
        merged.setUpdateTime(LocalDateTime.now());
        fusionPlanRepository.save(merged);
        appendLog("UPDATE", merged.getId(), merged.getPlanName(),
                "编辑并覆盖融合方案配置", op);
    }

    @Override
    @Transactional
    public void deleteFusionPlan(Long id, String operator) {
        String op = normalizeOperator(operator);
        Optional<FusionPlan> opt = fusionPlanRepository.findById(id);
        if (opt.isEmpty()) {
            throw new IllegalArgumentException("方案不存在");
        }
        FusionPlan target = opt.get();
        String nameSnapshot = target.getPlanName();
        boolean wasActive = Integer.valueOf(1).equals(target.getIsActive());
        fusionPlanRepository.deleteById(id);
        if (wasActive) {
            List<FusionPlan> rest = fusionPlanRepository.findAll();
            if (!rest.isEmpty()) {
                FusionPlan next = rest.get(0);
                next.setIsActive(1);
                next.setUpdateTime(LocalDateTime.now());
                fusionPlanRepository.save(next);
            }
        }
        appendLog("DELETE", id, nameSnapshot,
                "删除融合方案配置（持久化记录已移除；正在运行的融合流程不依赖该记录）", op);
    }

    @Override
    @Transactional
    public void copyFusionPlan(Long id, String newName, String operator) {
        String op = normalizeOperator(operator);
        FusionPlan original = fusionPlanRepository.findById(id).orElse(null);
        if (original == null) {
            throw new IllegalArgumentException("源方案不存在");
        }
        String candidate = newName != null && !newName.isBlank()
                ? newName.trim()
                : original.getPlanName() + "副本";
        candidate = ensureUniquePlanName(candidate);

        LocalDateTime now = LocalDateTime.now();
        FusionPlan copy = new FusionPlan();
        copy.setPlanName(candidate);
        copy.setPlanType(original.getPlanType());
        copy.setCameraIds(original.getCameraIds());
        copy.setOutputResolution(original.getOutputResolution());
        copy.setOutputFrameRate(original.getOutputFrameRate());
        copy.setOutputBitrate(original.getOutputBitrate());
        copy.setFusionType(original.getFusionType());
        copy.setSeamStrategy(original.getSeamStrategy());
        copy.setMaskImageSize(original.getMaskImageSize());
        copy.setMaskImageFormat(MASK_FORMAT_FIXED);
        copy.setIsActive(0);
        copy.setEnabled(1);
        copy.setSwitchMode(original.getSwitchMode());
        copy.setSwitchDuration(original.getSwitchDuration());
        copy.setRemark(original.getRemark());
        copy.setCreateTime(now);
        copy.setUpdateTime(now);
        validateAndNormalize(copy, null);
        FusionPlan saved = fusionPlanRepository.save(copy);
        appendLog("COPY", saved.getId(), saved.getPlanName(),
                "从方案 id=" + id + " 复制生成", op);
    }

    @Override
    @Transactional
    public void setPlanActivationAvailability(Long id, boolean available, String operator) {
        String op = normalizeOperator(operator);
        FusionPlan plan = fusionPlanRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("方案不存在"));
        if (available) {
            plan.setEnabled(1);
            appendLog("PLAN_ENABLE", plan.getId(), plan.getPlanName(),
                    "激活状态已设为已激活（可供融合方案切换等使用）", op);
        } else {
            plan.setEnabled(0);
            if (Integer.valueOf(1).equals(plan.getIsActive())) {
                plan.setIsActive(0);
            }
            appendLog("PLAN_DISABLE", plan.getId(), plan.getPlanName(),
                    "激活状态已设为禁用（不参与融合切换；若原为已采用方案则已清除采用标记）", op);
        }
        plan.setUpdateTime(LocalDateTime.now());
        fusionPlanRepository.save(plan);
    }

    @Override
    public FusionSwitchResultDTO switchFusionPlan(Long planId, Integer switchMode, Integer smoothDurationSeconds,
                                                  String operator, String triggerSource) {
        String trig = normalizeTrigger(triggerSource);
        String op = normalizeSwitchOperator(operator, trig);

        if (planId == null) {
            recordSwitchFailure(null, "-", switchMode, op, trig, "缺少目标方案 ID");
            throw new IllegalArgumentException("缺少目标方案 ID");
        }
        if (switchMode == null
                || (switchMode != FusionSwitchConstants.MODE_IMMEDIATE
                && switchMode != FusionSwitchConstants.MODE_SMOOTH)) {
            recordSwitchFailure(planId, "-", switchMode, op, trig, "切换模式无效，仅支持 0(立即切换)、1(平滑切换)");
            throw new IllegalArgumentException("切换模式无效，仅支持 0(立即切换)、1(平滑切换)");
        }

        FusionPlan target = fusionPlanRepository.findById(planId).orElse(null);
        if (target == null) {
            recordSwitchFailure(planId, "-", switchMode, op, trig, "方案不存在或已删除");
            throw new IllegalArgumentException("方案不存在");
        }
        if (!isPlanAvailableForFusionUse(target)) {
            recordSwitchFailure(planId, target.getPlanName(), switchMode, op, trig, "方案已禁用，无法切换");
            throw new IllegalArgumentException("方案已禁用，无法切换");
        }

        if (Integer.valueOf(1).equals(target.getIsActive())) {
            recordSwitchSuccess(target, switchMode, null, op, trig, "已为激活方案，跳过重复切换");
            return buildResultDto(true, target, switchMode, null, trig,
                    "目标方案已为当前激活方案", modeBehaviorHint(switchMode, null));
        }

        Integer smoothSecResolved = null;
        if (switchMode == FusionSwitchConstants.MODE_SMOOTH) {
            try {
                smoothSecResolved = resolveSmoothSeconds(target, smoothDurationSeconds);
            } catch (IllegalArgumentException e) {
                recordSwitchFailure(planId, target.getPlanName(), switchMode, op, trig, e.getMessage());
                throw e;
            }
            try {
                Thread.sleep(smoothSecResolved * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                recordSwitchFailure(planId, target.getPlanName(), switchMode, op, trig, "平滑切换过渡过程被中断");
                throw new IllegalStateException("平滑切换过渡过程被中断");
            }
        }

        Integer smoothSecFinal = smoothSecResolved;
        return transactionTemplate.execute(status ->
                applySwitchInTransaction(target.getId(), switchMode, smoothSecFinal, op, trig));
    }

    private FusionSwitchResultDTO applySwitchInTransaction(Long targetPlanId, int switchMode,
                                                           Integer smoothDurationSec,
                                                           String operator, String triggerSource) {
        FusionPlan target = fusionPlanRepository.findById(targetPlanId)
                .orElseThrow(() -> new IllegalStateException("切换事务中方案丢失"));
        deactivateAllExcept(targetPlanId);
        target.setIsActive(1);
        target.setSwitchMode(switchMode);
        if (smoothDurationSec != null) {
            target.setSwitchDuration(smoothDurationSec);
        }
        target.setUpdateTime(LocalDateTime.now());
        fusionPlanRepository.save(target);

        recordSwitchSuccess(target, switchMode, smoothDurationSec, operator, triggerSource,
                "全景视频输出环节已应用目标融合方案（RX-FR2.1 → RX-FR1.3）");

        return buildResultDto(true, target, switchMode, smoothDurationSec, triggerSource,
                "切换成功", modeBehaviorHint(switchMode, smoothDurationSec));
    }

    private static FusionSwitchResultDTO buildResultDto(boolean success, FusionPlan target, int switchMode,
                                                        Integer smoothDurationSec, String triggerSource,
                                                        String message, String modeHint) {
        FusionSwitchResultDTO dto = new FusionSwitchResultDTO();
        dto.setSuccess(success);
        dto.setMessage(message);
        dto.setTargetPlanId(target != null ? target.getId() : null);
        dto.setTargetPlanName(target != null ? target.getPlanName() : null);
        dto.setSwitchModeApplied(switchMode);
        dto.setSmoothDurationSecondsApplied(switchMode == FusionSwitchConstants.MODE_SMOOTH ? smoothDurationSec : null);
        dto.setTriggerSource(triggerSource);
        dto.setModeBehaviorHint(modeHint);
        return dto;
    }

    private static String modeBehaviorHint(int switchMode, Integer smoothDurationSec) {
        if (switchMode == FusionSwitchConstants.MODE_IMMEDIATE) {
            return "立即切换：快速终止当前方案并启用目标方案；Demo 场景可能出现极短黑帧。";
        }
        int sec = smoothDurationSec != null ? smoothDurationSec : 0;
        return String.format(Locale.ROOT,
                "平滑切换：Demo 以「渐进过渡」耗时约 %d 秒示意（无黑帧、无断层）；生产环境由融合引擎执行插值混合。", sec);
    }

    private int resolveSmoothSeconds(FusionPlan target, Integer overrideSeconds) {
        if (overrideSeconds != null) {
            if (overrideSeconds < SMOOTH_SEC_MIN || overrideSeconds > SMOOTH_SEC_MAX) {
                throw new IllegalArgumentException(
                        String.format(Locale.ROOT, "平滑过渡时长需在 %d～%d 秒之间", SMOOTH_SEC_MIN, SMOOTH_SEC_MAX));
            }
            return overrideSeconds;
        }
        Integer fromPlan = target.getSwitchDuration();
        if (fromPlan != null && fromPlan >= SMOOTH_SEC_MIN && fromPlan <= SMOOTH_SEC_MAX) {
            return fromPlan;
        }
        return 3;
    }

    private void recordSwitchSuccess(FusionPlan target, int switchMode, Integer smoothDurationSec,
                                     String operator, String triggerSource, String detail) {
        FusionSwitchHistory h = new FusionSwitchHistory();
        h.setPlanId(target.getId());
        h.setPlanName(target.getPlanName());
        h.setSwitchMode(switchMode);
        h.setOperatorName(operator);
        h.setTriggerSource(triggerSource);
        h.setSmoothDurationSec(switchMode == FusionSwitchConstants.MODE_SMOOTH ? smoothDurationSec : null);
        h.setResult("成功");
        h.setDetail(detail);
        h.setSwitchTime(LocalDateTime.now());
        switchHistoryRepository.save(h);
    }

    private void recordSwitchFailure(Long planId, String planNameHint, Integer switchMode,
                                     String operator, String triggerSource, String detail) {
        FusionSwitchHistory h = new FusionSwitchHistory();
        h.setPlanId(planId);
        h.setPlanName(planNameHint != null ? planNameHint : "-");
        h.setSwitchMode(switchMode != null ? switchMode : FusionSwitchConstants.MODE_IMMEDIATE);
        h.setOperatorName(operator);
        h.setTriggerSource(triggerSource);
        h.setSmoothDurationSec(null);
        h.setResult("失败");
        h.setDetail(detail);
        h.setSwitchTime(LocalDateTime.now());
        switchHistoryRepository.save(h);
    }

    private static String normalizeTrigger(String triggerSource) {
        if (triggerSource == null || triggerSource.isBlank()) {
            return FusionSwitchConstants.TRIGGER_MANUAL;
        }
        String t = triggerSource.trim();
        if (FusionSwitchConstants.TRIGGER_API.equalsIgnoreCase(t)) {
            return FusionSwitchConstants.TRIGGER_API;
        }
        return FusionSwitchConstants.TRIGGER_MANUAL;
    }

    private static String normalizeSwitchOperator(String operator, String triggerSource) {
        if (operator != null && !operator.isBlank()) {
            return operator.trim();
        }
        if (FusionSwitchConstants.TRIGGER_API.equals(triggerSource)) {
            return "外部业务系统(API)";
        }
        return "系统管理员";
    }

    @Override
    public List<FusionSwitchHistoryVO> getSwitchHistory() {
        return switchHistoryRepository.findAllByOrderBySwitchTimeDesc().stream()
                .map(this::toVo)
                .collect(Collectors.toList());
    }

    @Override
    public List<FusionPlanOperationLogVO> getFusionPlanOperationLogs() {
        return operationLogRepository.findTop100ByOrderByCreateTimeDesc().stream()
                .map(this::toOpVo)
                .collect(Collectors.toList());
    }

    private FusionSwitchHistoryVO toVo(FusionSwitchHistory h) {
        FusionSwitchHistoryVO vo = new FusionSwitchHistoryVO();
        vo.setTargetPlanId(h.getPlanId());
        vo.setTime(h.getSwitchTime());
        vo.setOperator(h.getOperatorName());
        vo.setTargetPlan(h.getPlanName());
        vo.setSwitchMode(Objects.equals(h.getSwitchMode(), FusionSwitchConstants.MODE_SMOOTH) ? "平滑切换" : "立即切换");
        vo.setTriggerSource(h.getTriggerSource() != null ? h.getTriggerSource()
                : FusionSwitchConstants.TRIGGER_MANUAL);
        vo.setSmoothDurationSec(h.getSmoothDurationSec());
        vo.setResult(h.getResult());
        vo.setDetail(h.getDetail());
        return vo;
    }

    private FusionPlanOperationLogVO toOpVo(FusionPlanOperationLog row) {
        FusionPlanOperationLogVO vo = new FusionPlanOperationLogVO();
        vo.setId(row.getId());
        vo.setActionType(row.getActionType());
        vo.setPlanId(row.getPlanId());
        vo.setPlanName(row.getPlanName());
        vo.setDetail(row.getDetail());
        vo.setOperatorName(row.getOperatorName());
        vo.setCreateTime(row.getCreateTime());
        return vo;
    }

    private void appendLog(String action, Long planId, String planName, String detail, String operator) {
        FusionPlanOperationLog row = new FusionPlanOperationLog();
        row.setActionType(action);
        row.setPlanId(planId);
        row.setPlanName(planName);
        row.setDetail(detail);
        row.setOperatorName(operator);
        row.setCreateTime(LocalDateTime.now());
        operationLogRepository.save(row);
    }

    private static String normalizeOperator(String operator) {
        if (operator == null || operator.isBlank()) {
            return "admin";
        }
        return operator.trim();
    }

    /**
     * 将请求中非空字段合并到实体并统一规范字段。
     */
    private void copyIncomingOnto(FusionPlan existing, FusionPlan incoming) {
        if (incoming.getPlanName() != null) {
            existing.setPlanName(incoming.getPlanName().trim());
        }
        if (incoming.getPlanType() != null) {
            existing.setPlanType(incoming.getPlanType());
        }
        if (incoming.getCameraIds() != null) {
            existing.setCameraIds(incoming.getCameraIds());
        }
        if (incoming.getOutputResolution() != null) {
            existing.setOutputResolution(incoming.getOutputResolution().trim());
        }
        if (incoming.getOutputFrameRate() != null) {
            existing.setOutputFrameRate(incoming.getOutputFrameRate());
        }
        if (incoming.getOutputBitrate() != null) {
            existing.setOutputBitrate(incoming.getOutputBitrate());
        }
        if (incoming.getFusionType() != null) {
            existing.setFusionType(incoming.getFusionType());
        }
        if (incoming.getSeamStrategy() != null) {
            existing.setSeamStrategy(incoming.getSeamStrategy());
        }
        if (incoming.getMaskImageSize() != null) {
            existing.setMaskImageSize(incoming.getMaskImageSize().trim());
        }
        if (incoming.getMaskImageFormat() != null) {
            existing.setMaskImageFormat(incoming.getMaskImageFormat());
        }
        if (incoming.getSwitchMode() != null) {
            existing.setSwitchMode(incoming.getSwitchMode());
        }
        if (incoming.getSwitchDuration() != null) {
            existing.setSwitchDuration(incoming.getSwitchDuration());
        }
        if (incoming.getRemark() != null) {
            existing.setRemark(incoming.getRemark());
        }
        if (incoming.getEnabled() != null) {
            existing.setEnabled(incoming.getEnabled());
        }
    }

    private void validateAndNormalize(FusionPlan plan, Long excludeIdForUniqueName) {
        if (plan.getPlanName() == null || plan.getPlanName().isBlank()) {
            throw new IllegalArgumentException("方案名称不能为空");
        }
        plan.setPlanName(plan.getPlanName().trim());
        if (plan.getFusionType() == null || plan.getFusionType().isBlank()) {
            throw new IllegalArgumentException("请选择融合类型（同层/跨层/多区域）");
        }
        if (!FUSION_TYPES.contains(plan.getFusionType())) {
            throw new IllegalArgumentException("融合类型必须为：同层融合、跨层融合、多区域融合");
        }
        plan.setPlanType(plan.getFusionType());

        if (plan.getCameraIds() == null || plan.getCameraIds().isBlank()) {
            throw new IllegalArgumentException("请选择至少 2 台参与融合的摄像机");
        }
        List<Long> camIds = parseCameraIds(plan.getCameraIds());
        if (camIds.size() < 2) {
            throw new IllegalArgumentException("融合至少需要选择 2 台摄像机");
        }
        LinkedHashSet<Long> uniq = new LinkedHashSet<>(camIds);
        if (uniq.size() != camIds.size()) {
            throw new IllegalArgumentException("摄像机列表中存在重复项");
        }
        validateCamerasOnline(camIds);

        if (plan.getOutputResolution() == null || plan.getOutputResolution().isBlank()) {
            throw new IllegalArgumentException("请配置输出分辨率");
        }
        plan.setOutputResolution(plan.getOutputResolution().trim().toLowerCase(Locale.ROOT).replace('×', 'x'));
        if (!SIZE_PATTERN.matcher(plan.getOutputResolution()).matches()) {
            throw new IllegalArgumentException("输出分辨率格式应为 宽x高，例如 3840x2160");
        }

        if (plan.getOutputFrameRate() == null) {
            throw new IllegalArgumentException("请配置视频帧率");
        }
        if (plan.getOutputFrameRate() < 1 || plan.getOutputFrameRate() > 60) {
            throw new IllegalArgumentException("视频帧率需在 1～60 fps 范围内");
        }

        if (plan.getOutputBitrate() == null) {
            throw new IllegalArgumentException("请配置视频码率");
        }
        if (plan.getOutputBitrate() < 512 || plan.getOutputBitrate() > 50000) {
            throw new IllegalArgumentException("视频码率需在 512～50000 kbps 范围内");
        }

        if (plan.getSeamStrategy() == null || plan.getSeamStrategy().isBlank()) {
            throw new IllegalArgumentException("请选择接缝位置策略（自动/手动）");
        }
        if (!SEAM_STRATEGIES.contains(plan.getSeamStrategy())) {
            throw new IllegalArgumentException("接缝策略仅支持：自动、手动");
        }

        if (plan.getMaskImageSize() == null || plan.getMaskImageSize().isBlank()) {
            throw new IllegalArgumentException("请配置 Mask 图输出尺寸");
        }
        plan.setMaskImageSize(plan.getMaskImageSize().trim().toLowerCase(Locale.ROOT).replace('×', 'x'));
        if (!SIZE_PATTERN.matcher(plan.getMaskImageSize()).matches()) {
            throw new IllegalArgumentException("Mask 图尺寸格式应为 宽x高，例如 3840x2160");
        }

        plan.setMaskImageFormat(MASK_FORMAT_FIXED);

        if (plan.getEnabled() == null) {
            plan.setEnabled(1);
        }
        if (Integer.valueOf(0).equals(plan.getEnabled()) && Integer.valueOf(1).equals(plan.getIsActive())) {
            throw new IllegalArgumentException("已禁用的融合方案不能作为已采用方案");
        }

        if (excludeIdForUniqueName == null && fusionPlanRepository.existsByPlanName(plan.getPlanName())) {
            throw new IllegalArgumentException("方案名称已存在");
        }
        if (excludeIdForUniqueName != null
                && fusionPlanRepository.existsByPlanNameAndIdNot(plan.getPlanName(), excludeIdForUniqueName)) {
            throw new IllegalArgumentException("方案名称已存在");
        }
    }

    private void validateCamerasOnline(List<Long> camIds) {
        for (Long id : camIds) {
            Optional<VideoDevice> devOpt = videoDeviceRepository.findById(id);
            if (devOpt.isEmpty()) {
                throw new IllegalArgumentException("摄像机不存在，ID=" + id);
            }
            VideoDevice d = devOpt.get();
            String st = d.getStatus() != null ? d.getStatus() : "离线";
            if (!"在线".equals(st)) {
                throw new IllegalArgumentException(
                        String.format(Locale.ROOT, "摄像机「%s」(ID=%s) 非在线状态，无法纳入融合方案",
                                d.getDeviceName() != null ? d.getDeviceName() : "-", id));
            }
        }
    }

    private String ensureUniquePlanName(String baseName) {
        if (!fusionPlanRepository.existsByPlanName(baseName)) {
            return baseName;
        }
        int n = 2;
        while (fusionPlanRepository.existsByPlanName(baseName + "(" + n + ")")) {
            n++;
        }
        return baseName + "(" + n + ")";
    }

    private void deactivateAllExcept(Long keepId) {
        for (FusionPlan p : fusionPlanRepository.findAll()) {
            if (keepId != null && keepId.equals(p.getId())) {
                continue;
            }
            if (Integer.valueOf(1).equals(p.getIsActive())) {
                p.setIsActive(0);
                p.setUpdateTime(LocalDateTime.now());
                fusionPlanRepository.save(p);
            }
        }
    }
}
