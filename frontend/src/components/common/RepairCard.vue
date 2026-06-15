<script setup lang="ts">
import { ref } from 'vue';
import { ElMessage } from 'element-plus';
import type { Repair } from '../../types/repair';
import { REPAIR_STATUS, type RepairStatus } from '../../constants/repair';
import { REPAIR_TYPE_TEXT } from '../../constants/repair';
import RepairStatusBadge from './RepairStatusBadge.vue';
import PermissionButton from './PermissionButton.vue';
import { useRepairStore } from '../../stores/repairStore';
import { useAuthStore } from '../../stores/authStore';

const props = defineProps<{
  repair: Repair;
  staffOptions?: Array<{ id: number; nickname: string }>;
}>();

const emit = defineEmits<{
  assign: [repairId: number, handlerId: number];
  status: [repairId: number, status: RepairStatus];
  rated: [repair: Repair];
}>();

const repairStore = useRepairStore();
const authStore = useAuthStore();

const rateDialogVisible = ref(false);
const ratingValue = ref(5);
const ratingComment = ref('');
const submitting = ref(false);

const canRate = () => {
  if (!authStore.can('repair:rate')) return false;
  if (props.repair.userId !== authStore.currentUser?.id) return false;
  return (
    (props.repair.status === REPAIR_STATUS.DONE || props.repair.status === REPAIR_STATUS.CLOSED) &&
    (props.repair.rating === undefined || props.repair.rating === null)
  );
};

const showRating = () => {
  return props.repair.rating !== undefined && props.repair.rating !== null;
};

function openRateDialog() {
  ratingValue.value = 5;
  ratingComment.value = '';
  rateDialogVisible.value = true;
}

async function submitRate() {
  if (!ratingValue.value) {
    ElMessage.warning('请选择星级');
    return;
  }
  submitting.value = true;
  try {
    const updated = await repairStore.rate(props.repair.id, {
      rating: ratingValue.value,
      ratingComment: ratingComment.value,
    });
    ElMessage.success('评价提交成功');
    rateDialogVisible.value = false;
    emit('rated', updated);
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <article class="repair-card">
    <div class="repair-card__head">
      <div>
        <strong>{{ repair.title }}</strong>
        <span>{{ REPAIR_TYPE_TEXT[repair.type] }} · {{ repair.user?.nickname || `用户 ${repair.userId}` }}</span>
      </div>
      <RepairStatusBadge :status="repair.status" />
    </div>
    <p>{{ repair.description }}</p>

    <div v-if="showRating()" class="repair-card__rating">
      <div class="rating-display">
        <el-rate :model-value="repair.rating" disabled size="small" />
        <span class="rating-score">{{ repair.rating }} 分</span>
      </div>
      <p v-if="repair.ratingComment" class="rating-comment">"{{ repair.ratingComment }}"</p>
    </div>

    <div class="repair-card__actions">
      <el-select
        v-if="staffOptions?.length"
        placeholder="处理人"
        size="small"
        :model-value="repair.handlerId"
        style="width: 132px"
        @change="(value: number) => $emit('assign', repair.id, value)"
      >
        <el-option v-for="staff in staffOptions" :key="staff.id" :label="staff.nickname" :value="staff.id" />
      </el-select>
      <PermissionButton permission="repair:update" size="small" @click="$emit('status', repair.id, REPAIR_STATUS.PROCESSING)">
        开始处理
      </PermissionButton>
      <PermissionButton permission="repair:update" size="small" type="success" @click="$emit('status', repair.id, REPAIR_STATUS.DONE)">
        标记完成
      </PermissionButton>
      <el-button v-if="canRate()" size="small" type="warning" @click="openRateDialog">去评价</el-button>
    </div>
  </article>

  <el-dialog v-model="rateDialogVisible" title="评价工单" width="420px">
    <div class="rate-form">
      <div class="rate-item">
        <label>服务评分</label>
        <el-rate v-model="ratingValue" :max="5" />
      </div>
      <div class="rate-item">
        <label>评价内容</label>
        <el-input
          v-model="ratingComment"
          type="textarea"
          :rows="3"
          placeholder="请分享您的体验和建议（选填）"
          maxlength="500"
          show-word-limit
        />
      </div>
    </div>
    <template #footer>
      <el-button @click="rateDialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="submitRate">提交评价</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.repair-card {
  border: 1px solid #dfe7d8;
  border-radius: 8px;
  background: #fff;
  padding: 16px;
}

.repair-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.repair-card strong,
.repair-card span {
  display: block;
}

.repair-card span {
  color: #778273;
  font-size: 13px;
  margin-top: 5px;
}

.repair-card p {
  color: #3e4b44;
  line-height: 1.65;
}

.repair-card__rating {
  padding: 10px 14px;
  background: #f7faf4;
  border-radius: 6px;
  margin-bottom: 12px;
}

.rating-display {
  display: flex;
  align-items: center;
  gap: 8px;
}

.rating-score {
  font-size: 14px;
  font-weight: 600;
  color: #e6a23c;
}

.rating-comment {
  margin: 6px 0 0 0;
  font-size: 13px;
  color: #5a6b5e;
  font-style: italic;
}

.repair-card__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.rate-form {
  display: grid;
  gap: 16px;
}

.rate-item {
  display: grid;
  gap: 8px;
}

.rate-item label {
  font-size: 14px;
  font-weight: 500;
  color: #3e4b44;
}
</style>
