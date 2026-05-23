package com.pvsystem.service.impl;

import com.pvsystem.constant.FusionSwitchConstants;
import com.pvsystem.dto.FusionPlanDTO;
import com.pvsystem.dto.FusionPlanOperationLogVO;
import com.pvsystem.dto.FusionPlanVO;
import com.pvsystem.dto.FusionSwitchBatchResultDTO;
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
import com.pvsystem.service.CameraCalibrationReadinessService;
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
    private final CameraCalibrationReadinessService calibrationReadinessService;
    private final TransactionTemplate transactionTemplate;

    public FusionPlanServiceImpl(FusionPlanRepository fusionPlanRepository,
                                 FusionSwitchHistoryRepository switchHistoryRepository,
                                 FusionPlanOperationLogRepository operationLogRepository,
                                 VideoDeviceRepository videoDeviceRepository,
                                 CameraCalibrationReadinessService calibrationReadinessService,
                                 TransactionTemplate transactionTemplate) {
        this.fusionPlanRepository = fusionPlanRepository;
        this.switchHistoryRepository = switchHistoryRepository;
        this.operationLogRepository = operationLogRepository;
        this.videoDeviceRepository = videoDeviceRepository;
        this.calibrationReadinessService = calibrationReadinessService;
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
        plan1.setRequireCalibration(0);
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
        plan2.setRequireCalibration(0);
        plan2.setCreateTime(now);
        plan2.setUpdateTime(now);
        fusionPlanRepository.save(plan2);
    }

    @Override
    public List<FusionPlan> getFusionPlanList(FusionPlanDTO query) {
        return fusionPlanRepository.findAll();
    }

    @Override
    public List<FusionPlanVO> getFusionPlanViewList(FusionPlanDTO query) {
        return getFusionPlanList(query).stream()
                .map(this::toView)
                .collect(Collectors.toList());
    }

    @Override
    public FusionPlan getFusionPlanById(Long id) {
        return fusionPlanRepository.findById(id).orElse(null);
    }

    @Override
    public FusionPlanVO getFusionPlanViewById(Long id) {
        FusionPlan plan = getFusionPlanById(id);
        return plan != null ? toView(plan) : null;
    }

    @Override
    public FusionPlan getActivePlan() {
        return listEffectiveFusionPlans().stream().findFirst().orElse(null);
    }

    @Override
    public List<FusionPlan> listEffectiveFusionPlans() {
        return fusionPlanRepository.findAll().stream()
                .filter(FusionPlanServiceImpl::isPlanEffectiveForFusionUse)
                .sorted(Comparator.comparing(FusionPlan::getId).reversed())
                .collect(Collectors.toList());
    }

    @Override
    public List<FusionPlanVO> listEffectiveFusionPlanViews() {
        return listEffectiveFusionPlans().stream()
                .map(this::toView)
                .collect(Collectors.toList());
    }

    @Override
    public List<FusionPlan> listActivatedFusionPlans() {
        return listEffectiveFusionPlans();
    }

    @Override
    public List<FusionPlanVO> listActivatedFusionPlanViews() {
        return listEffectiveFusionPlanViews();
    }

    private FusionPlanVO toView(FusionPlan plan) {
        FusionPlanVO vo = FusionPlanVO.fromEntity(plan);
        calibrationReadinessService.enrichFusionPlanView(vo);
        return vo;
    }

    @Override
    public boolean isPlanAvailableForFusion(FusionPlan plan) {
        return plan != null && isPlanEffectiveForFusionUse(plan);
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

    /** 配置未禁用：enabled 为 null 或 1 */
    private static boolean isPlanAvailableForFusionUse(FusionPlan p) {
        return p.getEnabled() == null || p.getEnabled() == 1;
    }

    /** 已生效且未禁用，可供视频融合拼接选用 */
    private static boolean isPlanEffectiveForFusionUse(FusionPlan p) {
        return isPlanAvailableForFusionUse(p) && Integer.valueOf(1).equals(p.getIsActive());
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
            if (Integer.valueOf(1).equals(plan.getIsActive()) && !isPlanAvailableForFusionUse(merged)) {
                throw new IllegalArgumentException("已禁用的融合方案不能设为已生效");
            }
            merged.setIsActive(plan.getIsActive());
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
        fusionPlanRepository.deleteById(id);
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
        copy.setRequireCalibration(original.getRequireCalibration());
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
                    "配置状态已设为已激活（可在融合方案切换中执行生效）", op);
        } else {
            plan.setEnabled(0);
            if (Integer.valueOf(1).equals(plan.getIsActive())) {
                plan.setIsActive(0);
            }
            appendLog("PLAN_DISABLE", plan.getId(), plan.getPlanName(),
                    "配置状态已设为禁用（不可执行生效；若原为已生效则已清除生效标记）", op);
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
            recordSwitchFailure(planId, target.getPlanName(), switchMode, op, trig, "方案已禁用，无法生效");
            throw new IllegalArgumentException("方案已禁用，无法生效");
        }

        if (Integer.valueOf(1).equals(target.getIsActive())) {
            recordSwitchSuccess(target, switchMode, null, op, trig, "方案已处于生效状态，跳过重复操作");
            return buildResultDto(true, target, switchMode, null, trig,
                    "目标方案已生效", modeBehaviorHint(switchMode, null));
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

    @Override
    public FusionSwitchBatchResultDTO switchFusionPlansBatch(List<Long> planIds, Integer switchMode,
                                                           Integer smoothDurationSeconds, String operator,
                                                           String triggerSource) {
        String trig = normalizeTrigger(triggerSource);
        String op = normalizeSwitchOperator(operator, trig);

        if (planIds == null || planIds.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一个融合方案");
        }
        if (switchMode == null
                || (switchMode != FusionSwitchConstants.MODE_IMMEDIATE
                && switchMode != FusionSwitchConstants.MODE_SMOOTH)) {
            throw new IllegalArgumentException("切换模式无效，仅支持 0(立即生效)、1(平滑生效)");
        }

        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long id : planIds) {
            if (id != null) {
                uniqueIds.add(id);
            }
        }
        if (uniqueIds.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一个有效的融合方案");
        }

        List<FusionPlan> toApply = new ArrayList<>();
        List<String> skippedNames = new ArrayList<>();
        List<String> failedDetails = new ArrayList<>();

        for (Long planId : uniqueIds) {
            FusionPlan target = fusionPlanRepository.findById(planId).orElse(null);
            if (target == null) {
                failedDetails.add("方案 ID=" + planId + " 不存在或已删除");
                continue;
            }
            if (!isPlanAvailableForFusionUse(target)) {
                failedDetails.add("「" + target.getPlanName() + "」已禁用，无法生效");
                continue;
            }
            if (Integer.valueOf(1).equals(target.getIsActive())) {
                skippedNames.add(target.getPlanName());
                continue;
            }
            toApply.add(target);
        }

        FusionSwitchBatchResultDTO result = new FusionSwitchBatchResultDTO();
        result.setSkippedCount(skippedNames.size());
        result.setSkippedPlanNames(skippedNames);
        result.setFailedCount(failedDetails.size());
        result.setFailedDetails(failedDetails);

        if (toApply.isEmpty()) {
            result.setAppliedCount(0);
            result.setSuccess(failedDetails.isEmpty());
            if (!failedDetails.isEmpty()) {
                result.setMessage("批量生效失败：" + String.join("；", failedDetails));
            } else if (!skippedNames.isEmpty()) {
                result.setMessage("所选方案均已生效，无需重复操作");
            } else {
                result.setMessage("没有可生效的方案");
            }
            return result;
        }

        Integer smoothSecResolved = null;
        if (switchMode == FusionSwitchConstants.MODE_SMOOTH) {
            try {
                smoothSecResolved = resolveSmoothSeconds(toApply.get(0), smoothDurationSeconds);
            } catch (IllegalArgumentException e) {
                for (FusionPlan p : toApply) {
                    recordSwitchFailure(p.getId(), p.getPlanName(), switchMode, op, trig, e.getMessage());
                }
                throw e;
            }
            try {
                Thread.sleep(smoothSecResolved * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                for (FusionPlan p : toApply) {
                    recordSwitchFailure(p.getId(), p.getPlanName(), switchMode, op, trig, "平滑生效过渡过程被中断");
                }
                throw new IllegalStateException("平滑生效过渡过程被中断");
            }
        }

        Integer smoothSecFinal = smoothSecResolved;
        int mode = switchMode;
        return transactionTemplate.execute(status ->
                applyBatchSwitchInTransaction(toApply, mode, smoothSecFinal, op, trig, result, failedDetails));
    }

    private FusionSwitchBatchResultDTO applyBatchSwitchInTransaction(List<FusionPlan> toApply, int switchMode,
                                                                     Integer smoothDurationSec, String operator,
                                                                     String triggerSource,
                                                                     FusionSwitchBatchResultDTO result,
                                                                     List<String> failedDetails) {
        List<String> appliedNames = new ArrayList<>();
        for (FusionPlan pending : toApply) {
            FusionPlan target = fusionPlanRepository.findById(pending.getId())
                    .orElseThrow(() -> new IllegalStateException("批量生效事务中方案丢失: " + pending.getId()));
            if (Integer.valueOf(1).equals(target.getIsActive())) {
                result.getSkippedPlanNames().add(target.getPlanName());
                continue;
            }
            target.setIsActive(1);
            target.setSwitchMode(switchMode);
            if (smoothDurationSec != null) {
                target.setSwitchDuration(smoothDurationSec);
            }
            target.setUpdateTime(LocalDateTime.now());
            fusionPlanRepository.save(target);
            recordSwitchSuccess(target, switchMode, smoothDurationSec, operator, triggerSource,
                    "批量生效：方案已可在视频融合拼接模块选用（RX-FR2.2）");
            appliedNames.add(target.getPlanName());
        }

        result.setAppliedPlanNames(appliedNames);
        result.setAppliedCount(appliedNames.size());
        result.setSkippedCount(result.getSkippedPlanNames().size());
        result.setFailedCount(failedDetails.size());
        result.setFailedDetails(failedDetails);
        result.setSuccess(appliedNames.size() > 0 && failedDetails.isEmpty());

        if (appliedNames.isEmpty() && !failedDetails.isEmpty()) {
            result.setMessage("批量生效失败：" + String.join("；", failedDetails));
        } else if (appliedNames.isEmpty()) {
            result.setMessage("所选方案均已生效，无需重复操作");
            result.setSuccess(true);
        } else {
            StringBuilder msg = new StringBuilder(String.format(Locale.ROOT,
                    "已成功生效 %d 个方案：%s", appliedNames.size(), String.join("、", appliedNames)));
            if (!result.getSkippedPlanNames().isEmpty()) {
                msg.append(String.format(Locale.ROOT, "；跳过已生效 %d 个：%s",
                        result.getSkippedPlanNames().size(), String.join("、", result.getSkippedPlanNames())));
            }
            if (!failedDetails.isEmpty()) {
                msg.append("；失败：").append(String.join("；", failedDetails));
            }
            result.setMessage(msg.toString());
        }
        return result;
    }

    @Override
    public FusionSwitchBatchResultDTO deactivateFusionPlansBatch(List<Long> planIds, String operator,
                                                                 String triggerSource) {
        String trig = normalizeTrigger(triggerSource);
        String op = normalizeSwitchOperator(operator, trig);

        if (planIds == null || planIds.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一个融合方案");
        }

        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long id : planIds) {
            if (id != null) {
                uniqueIds.add(id);
            }
        }
        if (uniqueIds.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一个有效的融合方案");
        }

        List<FusionPlan> toDeactivate = new ArrayList<>();
        List<String> skippedNames = new ArrayList<>();
        List<String> failedDetails = new ArrayList<>();

        for (Long planId : uniqueIds) {
            FusionPlan target = fusionPlanRepository.findById(planId).orElse(null);
            if (target == null) {
                failedDetails.add("方案 ID=" + planId + " 不存在或已删除");
                continue;
            }
            if (!Integer.valueOf(1).equals(target.getIsActive())) {
                skippedNames.add(target.getPlanName());
                continue;
            }
            toDeactivate.add(target);
        }

        FusionSwitchBatchResultDTO result = new FusionSwitchBatchResultDTO();
        result.setSkippedCount(skippedNames.size());
        result.setSkippedPlanNames(skippedNames);
        result.setFailedCount(failedDetails.size());
        result.setFailedDetails(failedDetails);

        if (toDeactivate.isEmpty()) {
            result.setAppliedCount(0);
            result.setSuccess(failedDetails.isEmpty());
            if (!failedDetails.isEmpty()) {
                result.setMessage("批量失效失败：" + String.join("；", failedDetails));
            } else if (!skippedNames.isEmpty()) {
                result.setMessage("所选方案均未生效，无需重复操作");
            } else {
                result.setMessage("没有可失效的方案");
            }
            return result;
        }

        return transactionTemplate.execute(status ->
                applyBatchDeactivateInTransaction(toDeactivate, op, trig, result, failedDetails));
    }

    private FusionSwitchBatchResultDTO applyBatchDeactivateInTransaction(List<FusionPlan> toDeactivate,
                                                                         String operator, String triggerSource,
                                                                         FusionSwitchBatchResultDTO result,
                                                                         List<String> failedDetails) {
        List<String> deactivatedNames = new ArrayList<>();
        for (FusionPlan pending : toDeactivate) {
            FusionPlan target = fusionPlanRepository.findById(pending.getId())
                    .orElseThrow(() -> new IllegalStateException("批量失效事务中方案丢失: " + pending.getId()));
            if (!Integer.valueOf(1).equals(target.getIsActive())) {
                result.getSkippedPlanNames().add(target.getPlanName());
                continue;
            }
            target.setIsActive(0);
            target.setUpdateTime(LocalDateTime.now());
            fusionPlanRepository.save(target);
            recordSwitchSuccess(target, FusionSwitchConstants.MODE_IMMEDIATE, null, operator, triggerSource,
                    "批量失效：方案已从视频融合拼接可选列表移除（RX-FR2.2）");
            deactivatedNames.add(target.getPlanName());
        }

        result.setAppliedPlanNames(deactivatedNames);
        result.setAppliedCount(deactivatedNames.size());
        result.setSkippedCount(result.getSkippedPlanNames().size());
        result.setFailedCount(failedDetails.size());
        result.setFailedDetails(failedDetails);
        result.setSuccess(failedDetails.isEmpty());

        if (deactivatedNames.isEmpty() && !failedDetails.isEmpty()) {
            result.setMessage("批量失效失败：" + String.join("；", failedDetails));
        } else if (deactivatedNames.isEmpty()) {
            result.setMessage("所选方案均未生效，无需重复操作");
            result.setSuccess(true);
        } else {
            StringBuilder msg = new StringBuilder(String.format(Locale.ROOT,
                    "已成功失效 %d 个方案：%s", deactivatedNames.size(), String.join("、", deactivatedNames)));
            if (!result.getSkippedPlanNames().isEmpty()) {
                msg.append(String.format(Locale.ROOT, "；跳过未生效 %d 个：%s",
                        result.getSkippedPlanNames().size(), String.join("、", result.getSkippedPlanNames())));
            }
            if (!failedDetails.isEmpty()) {
                msg.append("；失败：").append(String.join("；", failedDetails));
            }
            boolean noEffectiveLeft = fusionPlanRepository.findAll().stream()
                    .noneMatch(FusionPlanServiceImpl::isPlanEffectiveForFusionUse);
            if (noEffectiveLeft && !deactivatedNames.isEmpty()) {
                msg.append("；当前无任何生效方案（系统允许此状态）");
            }
            result.setMessage(msg.toString());
        }
        return result;
    }

    private FusionSwitchResultDTO applySwitchInTransaction(Long targetPlanId, int switchMode,
                                                           Integer smoothDurationSec,
                                                           String operator, String triggerSource) {
        FusionPlan target = fusionPlanRepository.findById(targetPlanId)
                .orElseThrow(() -> new IllegalStateException("生效事务中方案丢失"));
        target.setIsActive(1);
        target.setSwitchMode(switchMode);
        if (smoothDurationSec != null) {
            target.setSwitchDuration(smoothDurationSec);
        }
        target.setUpdateTime(LocalDateTime.now());
        fusionPlanRepository.save(target);

        recordSwitchSuccess(target, switchMode, smoothDurationSec, operator, triggerSource,
                "融合方案已生效，可在视频融合拼接模块选用（RX-FR2.2）");

        return buildResultDto(true, target, switchMode, smoothDurationSec, triggerSource,
                "生效成功", modeBehaviorHint(switchMode, smoothDurationSec));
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
            return "立即生效：目标方案立即可在视频融合拼接模块选用；不影响其他已生效方案。";
        }
        int sec = smoothDurationSec != null ? smoothDurationSec : 0;
        return String.format(Locale.ROOT,
                "平滑生效：Demo 以约 %d 秒示意过渡后标记为已生效；不影响其他已生效方案。", sec);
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
        if (incoming.getRequireCalibration() != null) {
            existing.setRequireCalibration(incoming.getRequireCalibration());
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

        if (plan.getRequireCalibration() == null) {
            plan.setRequireCalibration(1);
        }
        if (plan.getRequireCalibration() != 0 && plan.getRequireCalibration() != 1) {
            throw new IllegalArgumentException("「须全部标定」仅支持开启(1)或关闭(0)");
        }
        calibrationReadinessService.assertPlanCamerasCalibratedForSave(plan, camIds);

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
            throw new IllegalArgumentException("已禁用的融合方案不能设为已生效");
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

}
