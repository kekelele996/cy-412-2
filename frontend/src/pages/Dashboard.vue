<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts';
import StatCard from '../components/common/StatCard.vue';
import RepairStatusBadge from '../components/common/RepairStatusBadge.vue';
import AnnouncementCard from '../components/common/AnnouncementCard.vue';
import EmptyState from '../components/common/EmptyState.vue';
import { useRepairStore } from '../stores/repairStore';
import { usePaymentStore } from '../stores/paymentStore';
import { listAnnouncements, markAnnouncementRead } from '../api/announcement';
import { useRepairStats } from '../hooks/useRepairStats';
import { useAuthStore } from '../stores/authStore';
import type { Announcement } from '../types/announcement';

const repairStore = useRepairStore();
const paymentStore = usePaymentStore();
const authStore = useAuthStore();
const announcements = ref<Announcement[]>([]);
const chartEl = ref<HTMLDivElement | null>(null);
const satisfactionChartEl = ref<HTMLDivElement | null>(null);
const repairStats = useRepairStats(ref(repairStore.repairs));

const canViewStats = computed(() => authStore.can('repair:stats'));

const ratedCount = computed(() =>
  repairStore.repairs.filter((item) => item.rating !== undefined && item.rating !== null).length,
);

async function refresh() {
  await Promise.all([repairStore.fetchRepairs(), paymentStore.fetchPayments()]);
  announcements.value = await listAnnouncements();
  if (canViewStats.value) {
    await repairStore.fetchSatisfactionStats();
  }
}

function renderChart() {
  if (!chartEl.value) return;
  const chart = echarts.init(chartEl.value);
  chart.setOption({
    tooltip: { trigger: 'axis' },
    grid: { left: 32, right: 18, bottom: 28, top: 24 },
    xAxis: { type: 'category', data: ['周一', '周二', '周三', '周四', '周五', '周六'] },
    yAxis: { type: 'value' },
    series: [
      {
        name: '工单',
        type: 'line',
        smooth: true,
        data: [4, 7, 5, 9, 6, repairStore.repairs.length],
        areaStyle: { color: 'rgba(69, 98, 79, 0.12)' },
        itemStyle: { color: '#45624f' },
      },
    ],
  });
}

function renderSatisfactionChart() {
  if (!satisfactionChartEl.value || !canViewStats.value) return;
  const chart = echarts.init(satisfactionChartEl.value);
  const stats = repairStore.satisfactionStats;
  const dates = stats.map((item) => {
    const d = new Date(item.date);
    return `${d.getMonth() + 1}/${d.getDate()}`;
  });
  const avgRatings = stats.map((item) => item.avgRating);
  chart.setOption({
    tooltip: {
      trigger: 'axis',
      formatter: (params: any) => {
        const data = params[0];
        const dayStat = stats[data.dataIndex];
        return `${data.name}<br/>平均分: ${dayStat.avgRating}<br/>评价数: ${dayStat.count}`;
      },
    },
    grid: { left: 40, right: 18, bottom: 28, top: 24 },
    xAxis: {
      type: 'category',
      data: dates,
      axisLabel: { interval: Math.floor(dates.length / 6), fontSize: 11 },
    },
    yAxis: {
      type: 'value',
      min: 0,
      max: 5,
      interval: 1,
      axisLabel: { formatter: '{value} 分' },
    },
    series: [
      {
        name: '满意度',
        type: 'line',
        smooth: true,
        data: avgRatings,
        areaStyle: { color: 'rgba(230, 162, 60, 0.15)' },
        itemStyle: { color: '#e6a23c' },
        lineStyle: { color: '#e6a23c', width: 2 },
      },
    ],
  });
}

async function readAnnouncement(id: number) {
  await markAnnouncementRead(id);
  announcements.value = await listAnnouncements();
}

onMounted(async () => {
  await refresh();
  renderChart();
  if (canViewStats.value) {
    renderSatisfactionChart();
  }
});

watch(() => repairStore.repairs.length, renderChart);
watch(() => repairStore.satisfactionStats, renderSatisfactionChart, { deep: true });
</script>

<template>
  <section>
    <div class="stats-row">
      <StatCard label="待分配工单" :value="repairStats.pending" hint="需物业派单" tone="amber" />
      <StatCard label="处理中工单" :value="repairStats.processing" hint="含已分配" tone="blue" />
      <StatCard label="本月待收" :value="`¥${paymentStore.unpaidAmount.toFixed(2)}`" hint="支付宝沙箱模拟" tone="green" />
      <StatCard label="公告阅读" :value="announcements.reduce((sum, item) => sum + item.readCount, 0)" hint="累计阅读数" tone="red" />
      <StatCard
        v-if="canViewStats"
        label="平均满意度"
        :value="repairStore.avgRating ? repairStore.avgRating + ' 分' : '暂无'"
        :hint="`已评价 ${ratedCount} 单`"
        tone="amber"
      />
    </div>

    <div class="page-grid two-col">
      <section class="section-panel">
        <div class="section-title">
          <h2>工单趋势</h2>
          <el-button size="small" @click="refresh">刷新</el-button>
        </div>
        <div ref="chartEl" class="chart"></div>
        <div class="mini-repairs">
          <div v-for="repair in repairStore.repairs.slice(0, 3)" :key="repair.id">
            <span>{{ repair.title }}</span>
            <RepairStatusBadge :status="repair.status" />
          </div>
        </div>
      </section>

      <section v-if="canViewStats" class="section-panel">
        <div class="section-title">
          <h2>近30天满意度走势</h2>
          <el-tag size="small" type="warning">平均分 {{ repairStore.avgRating || 0 }} 分</el-tag>
        </div>
        <div ref="satisfactionChartEl" class="chart"></div>
        <div class="mini-stats">
          <div>
            <span>近30天评价数</span>
            <strong>{{ repairStore.satisfactionStats.reduce((sum, item) => sum + item.count, 0) }} 条</strong>
          </div>
          <div>
            <span>有评分的天数</span>
            <strong>{{ repairStore.satisfactionStats.filter((item) => item.count > 0).length }} 天</strong>
          </div>
        </div>
      </section>

      <section v-else class="section-panel">
        <div class="section-title">
          <h2>最新公告</h2>
        </div>
        <div v-if="announcements.length" class="list-stack">
          <AnnouncementCard
            v-for="announcement in announcements.slice(0, 3)"
            :key="announcement.id"
            :announcement="announcement"
            @read="readAnnouncement"
          />
        </div>
        <EmptyState v-else title="暂无公告" />
      </section>
    </div>

    <section v-if="canViewStats" class="section-panel">
      <div class="section-title">
        <h2>最新公告</h2>
      </div>
      <div v-if="announcements.length" class="list-stack">
        <AnnouncementCard
          v-for="announcement in announcements.slice(0, 3)"
          :key="announcement.id"
          :announcement="announcement"
          @read="readAnnouncement"
        />
      </div>
      <EmptyState v-else title="暂无公告" />
    </section>
  </section>
</template>

<style scoped>
.chart {
  width: 100%;
  height: 280px;
}

.mini-repairs {
  display: grid;
  gap: 10px;
  margin-top: 14px;
}

.mini-repairs div {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 0;
  border-top: 1px solid #e5ecdf;
}

.mini-stats {
  display: flex;
  gap: 24px;
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px solid #e5ecdf;
}

.mini-stats div {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.mini-stats span {
  font-size: 13px;
  color: #778273;
}

.mini-stats strong {
  font-size: 18px;
  color: #3e4b44;
}
</style>
