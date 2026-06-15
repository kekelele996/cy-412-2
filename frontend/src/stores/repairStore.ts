import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import { assignRepair, getSatisfactionStats, listRepairs, rateRepair, updateRepairStatus } from '../api/repair';
import { REPAIR_STATUS, type RepairStatus } from '../constants/repair';
import type { Repair, RepairRatePayload, SatisfactionDayStat } from '../types/repair';

export const useRepairStore = defineStore('repair', () => {
  const repairs = ref<Repair[]>([]);
  const loading = ref(false);
  const activeStatus = ref<RepairStatus | 'all'>('all');
  const satisfactionStats = ref<SatisfactionDayStat[]>([]);

  const pendingCount = computed(() => repairs.value.filter((item) => item.status === REPAIR_STATUS.PENDING).length);
  const processingCount = computed(() =>
    repairs.value.filter((item) => item.status === REPAIR_STATUS.ASSIGNED || item.status === REPAIR_STATUS.PROCESSING).length,
  );

  const avgRating = computed(() => {
    const rated = repairs.value.filter((item) => item.rating !== undefined && item.rating !== null);
    if (rated.length === 0) return 0;
    const sum = rated.reduce((acc, item) => acc + (item.rating || 0), 0);
    return Math.round((sum / rated.length) * 10) / 10;
  });

  async function fetchRepairs(status: RepairStatus | 'all' = activeStatus.value) {
    loading.value = true;
    activeStatus.value = status;
    try {
      repairs.value = await listRepairs(status);
    } finally {
      loading.value = false;
    }
  }

  async function assign(id: number, handlerId: number) {
    const updated = await assignRepair(id, handlerId);
    repairs.value = repairs.value.map((item) => (item.id === id ? updated : item));
  }

  async function updateStatus(id: number, status: RepairStatus) {
    const updated = await updateRepairStatus(id, status);
    repairs.value = repairs.value.map((item) => (item.id === id ? updated : item));
  }

  async function rate(id: number, data: RepairRatePayload) {
    const updated = await rateRepair(id, data);
    repairs.value = repairs.value.map((item) => (item.id === id ? updated : item));
    return updated;
  }

  async function fetchSatisfactionStats() {
    satisfactionStats.value = await getSatisfactionStats();
    return satisfactionStats.value;
  }

  return {
    repairs,
    loading,
    activeStatus,
    satisfactionStats,
    pendingCount,
    processingCount,
    avgRating,
    fetchRepairs,
    assign,
    updateStatus,
    rate,
    fetchSatisfactionStats,
  };
});
