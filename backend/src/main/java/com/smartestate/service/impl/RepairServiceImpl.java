package com.smartestate.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartestate.common.ErrorCode;
import com.smartestate.constants.LogTemplates;
import com.smartestate.constants.Messages;
import com.smartestate.constants.RepairConstants;
import com.smartestate.constants.UserConstants;
import com.smartestate.dto.RepairAssignRequest;
import com.smartestate.dto.RepairRequest;
import com.smartestate.dto.RepairStatusRequest;
import com.smartestate.entity.Repair;
import com.smartestate.entity.User;
import com.smartestate.mapper.RepairMapper;
import com.smartestate.mapper.UserMapper;
import com.smartestate.service.OperationLogService;
import com.smartestate.service.RepairService;
import com.smartestate.utils.CommonFormatter;
import com.smartestate.utils.LogUtil;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class RepairServiceImpl implements RepairService {
    private final RepairMapper repairMapper;
    private final UserMapper userMapper;
    private final OperationLogService operationLogService;

    private static final Map<String, String> STATUS_TEMPLATE = Map.of(
            RepairConstants.PENDING, LogTemplates.REPAIR_STATUS_PENDING,
            RepairConstants.ASSIGNED, LogTemplates.REPAIR_STATUS_ASSIGNED,
            RepairConstants.PROCESSING, LogTemplates.REPAIR_STATUS_PROCESSING,
            RepairConstants.DONE, LogTemplates.REPAIR_STATUS_DONE,
            RepairConstants.CLOSED, LogTemplates.REPAIR_STATUS_CLOSED
    );

    public RepairServiceImpl(RepairMapper repairMapper, UserMapper userMapper, OperationLogService operationLogService) {
        this.repairMapper = repairMapper;
        this.userMapper = userMapper;
        this.operationLogService = operationLogService;
    }

    @Override
    public List<Repair> list(String status, String role) {
        LambdaQueryWrapper<Repair> wrapper = new LambdaQueryWrapper<Repair>().orderByDesc(Repair::getCreatedAt);
        if (StringUtils.hasText(status)) {
            wrapper.eq(Repair::getStatus, status);
        }
        List<Repair> repairs = repairMapper.selectList(wrapper);
        repairs.forEach(this::hydrate);
        LogUtil.info(LogTemplates.REPAIR_LIST, status == null ? "all" : status, role);
        return repairs;
    }

    @Override
    public Repair create(Long userId, String role, RepairRequest request) {
        Repair repair = new Repair();
        repair.setUserId(userId);
        repair.setTitle(request.getTitle());
        repair.setDescription(request.getDescription());
        repair.setType(StringUtils.hasText(request.getType()) ? request.getType() : "other");
        repair.setImages("");
        repair.setStatus(RepairConstants.PENDING);
        repair.setCreatedAt(LocalDateTime.now());
        repair.setUpdatedAt(LocalDateTime.now());
        repairMapper.insert(repair);
        operationLogService.record(userId, role, "repair.create", "Repair", repair.getId(),
                String.format(LogTemplates.REPAIR_CREATE, repair.getId(), role) + " | " + Messages.FRONT_REPAIR_CREATED);
        hydrate(repair);
        return repair;
    }

    @Override
    public Repair assign(Long id, String role, RepairAssignRequest request) {
        Repair repair = repairMapper.selectById(id);
        if (repair == null) {
            throw new IllegalArgumentException(ErrorCode.REPAIR_NOT_FOUND.format(id, role));
        }
        User handler = userMapper.selectById(request.getHandlerId());
        if (handler == null || !(UserConstants.STAFF.equals(handler.getRole()) || UserConstants.ADMIN.equals(handler.getRole()))) {
            throw new IllegalArgumentException(ErrorCode.REPAIR_HANDLER_INVALID.format(id, role));
        }
        repair.setHandlerId(request.getHandlerId());
        repair.setStatus(RepairConstants.ASSIGNED);
        repair.setUpdatedAt(LocalDateTime.now());
        repairMapper.updateById(repair);
        operationLogService.record(request.getHandlerId(), role, "repair.assign", "Repair", id,
                String.format(LogTemplates.REPAIR_ASSIGN, id, request.getHandlerId(), role) + " | " +
                        String.format(Messages.BACK_REPAIR_ASSIGNED, id, role));
        hydrate(repair);
        return repair;
    }

    @Override
    public Repair updateStatus(Long id, String role, RepairStatusRequest request) {
        if (!RepairConstants.ALL_STATUSES.contains(request.getStatus())) {
            throw new IllegalArgumentException(ErrorCode.REPAIR_STATUS_INVALID.format(request.getStatus(), role));
        }
        Repair repair = repairMapper.selectById(id);
        if (repair == null) {
            throw new IllegalArgumentException(ErrorCode.REPAIR_NOT_FOUND.format(id, role));
        }
        repair.setStatus(request.getStatus());
        repair.setUpdatedAt(LocalDateTime.now());
        repairMapper.updateById(repair);
        String template = STATUS_TEMPLATE.getOrDefault(request.getStatus(), LogTemplates.REPAIR_STATUS_PENDING);
        operationLogService.record(repair.getUserId(), role, "repair.status", "Repair", id,
                String.format(template, id, role) + " | formatter=" + CommonFormatter.repairStatusText(request.getStatus()));
        hydrate(repair);
        return repair;
    }

    @Override
    public Repair rate(Long id, Long userId, String role, RepairRateRequest request) {
        if (request.getRating() == null || request.getRating() < 1 || request.getRating() > 5) {
            throw new IllegalArgumentException(ErrorCode.REPAIR_RATE_INVALID.format(id, role));
        }
        Repair repair = repairMapper.selectById(id);
        if (repair == null) {
            throw new IllegalArgumentException(ErrorCode.REPAIR_NOT_FOUND.format(id, role));
        }
        if (!RepairConstants.DONE.equals(repair.getStatus()) && !RepairConstants.CLOSED.equals(repair.getStatus())) {
            throw new IllegalArgumentException(ErrorCode.REPAIR_RATE_STATUS_INVALID.format(id, role));
        }
        if (!repair.getUserId().equals(userId)) {
            throw new IllegalArgumentException(ErrorCode.REPAIR_RATE_PERMISSION_DENIED.format(id, role));
        }
        repair.setRating(request.getRating());
        repair.setRatingComment(request.getRatingComment());
        repair.setUpdatedAt(LocalDateTime.now());
        repairMapper.updateById(repair);
        operationLogService.record(userId, role, "repair.rate", "Repair", id,
                String.format(LogTemplates.REPAIR_RATING, id, request.getRating(), role) + " | " + Messages.FRONT_REPAIR_RATED);
        hydrate(repair);
        return repair;
    }

    @Override
    public List<Map<String, Object>> getSatisfactionStats(String role) {
        LocalDate today = LocalDate.now();
        LocalDate startDate = today.minusDays(29);
        List<Map<String, Object>> result = new ArrayList<>();
        LambdaQueryWrapper<Repair> wrapper = new LambdaQueryWrapper<Repair>()
                .isNotNull(Repair::getRating)
                .ge(Repair::getUpdatedAt, startDate.atStartOfDay())
                .le(Repair::getUpdatedAt, today.atTime(23, 59, 59))
                .orderByAsc(Repair::getUpdatedAt);
        List<Repair> ratedRepairs = repairMapper.selectList(wrapper);
        Map<LocalDate, List<Integer>> dailyRatings = new LinkedHashMap<>();
        for (int i = 0; i < 30; i++) {
            LocalDate date = startDate.plusDays(i);
            dailyRatings.put(date, new ArrayList<>());
        }
        for (Repair repair : ratedRepairs) {
            LocalDate date = repair.getUpdatedAt().toLocalDate();
            if (dailyRatings.containsKey(date) && repair.getRating() != null) {
                dailyRatings.get(date).add(repair.getRating());
            }
        }
        for (Map.Entry<LocalDate, List<Integer>> entry : dailyRatings.entrySet()) {
            Map<String, Object> dayStats = new LinkedHashMap<>();
            dayStats.put("date", entry.getKey().toString());
            List<Integer> ratings = entry.getValue();
            int count = ratings.size();
            dayStats.put("count", count);
            if (count > 0) {
                double avg = ratings.stream().mapToInt(Integer::intValue).average().orElse(0.0);
                BigDecimal avgRounded = BigDecimal.valueOf(avg).setScale(1, RoundingMode.HALF_UP);
                dayStats.put("avgRating", avgRounded.doubleValue());
            } else {
                dayStats.put("avgRating", 0.0);
            }
            result.add(dayStats);
        }
        LogUtil.info(LogTemplates.DASHBOARD_STATS, role);
        return result;
    }

    private void hydrate(Repair repair) {
        if (repair.getUserId() != null) {
            User user = userMapper.selectById(repair.getUserId());
            if (user != null) user.setPasswordHash(null);
            repair.setUser(user);
        }
        if (repair.getHandlerId() != null) {
            User handler = userMapper.selectById(repair.getHandlerId());
            if (handler != null) handler.setPasswordHash(null);
            repair.setHandler(handler);
        }
    }
}
