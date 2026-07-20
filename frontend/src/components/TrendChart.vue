<template>
  <div class="trend-chart">
    <div class="trend-filter">
      <el-select v-model="deviceId" placeholder="选择设备" filterable style="width: 200px" @change="onDeviceChange">
        <el-option v-for="d in devices" :key="d.id" :label="d.name" :value="d.id" />
      </el-select>
      <el-select v-model="factorCodes" placeholder="选择因子（可多选）" multiple clearable style="width: 280px; margin-left: 12px" @change="loadData">
        <el-option v-for="f in filteredFactors" :key="f.code" :label="f.name" :value="f.code" />
      </el-select>
      <el-radio-group v-model="dataType" @change="loadData" style="margin-left: 12px">
        <el-radio-button value="realtime">实时</el-radio-button>
        <el-radio-button value="minutely">分钟</el-radio-button>
        <el-radio-button value="hourly">小时</el-radio-button>
      </el-radio-group>
      <el-select v-model="hours" style="width: 120px; margin-left: 12px" @change="loadData">
        <el-option label="最近6小时" :value="6" />
        <el-option label="最近12小时" :value="12" />
        <el-option label="最近24小时" :value="24" />
        <el-option label="最近3天" :value="72" />
        <el-option label="最近7天" :value="168" />
      </el-select>
      <el-button v-if="seriesMap.size > 0" link type="primary" style="margin-left: 8px" @click="resetChart">刷新</el-button>
    </div>
    <div ref="chartRef" style="height: 420px; margin-top: 12px"></div>
    <div v-if="factorCodes.length > 1" style="padding: 0 12px; display: flex; gap: 16px; flex-wrap: wrap; margin-top: 4px">
      <span v-for="(s, code) in seriesMap" :key="code" style="font-size: 13px; color: #606266">
        <span :style="{ display: 'inline-block', width: 12, height: 12, borderRadius: 3, background: colorPalette[s.colorIndex % colorPalette.length], verticalAlign: 'middle', marginRight: 4 }"></span>
        {{ s.label }}
      </span>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, nextTick, onUnmounted, shallowRef } from 'vue'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { DataZoomComponent, GridComponent, LegendComponent, MarkLineComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { getDeviceTrend, getDeviceDataByType } from '../api'

echarts.use([
  LineChart,
  DataZoomComponent,
  GridComponent,
  LegendComponent,
  MarkLineComponent,
  TooltipComponent,
  CanvasRenderer
])

const props = defineProps({
  devices: { type: Array, required: true },
  factors: { type: Array, default: () => [] }
})

const colorPalette = [
  '#409eff', '#67c23a', '#f56c6c', '#e6a23c', '#909399',
  '#5470c6', '#91cc75', '#fac858', '#ee6666', '#73c0de',
  '#3ba272', '#fc8452', '#9a60b4', '#ea7ccc'
]

const deviceId = ref(null)
const factorCodes = ref([])
const dataType = ref('realtime')
const hours = ref(24)
const chartRef = ref()
const seriesMap = shallowRef(new Map())
const deviceFactorCodes = ref([])

let chart = null

const filteredFactors = computed(() => {
  if (!deviceId.value || deviceFactorCodes.value.length === 0) return props.factors
  return props.factors.filter(f => deviceFactorCodes.value.includes(f.code))
})

const loadDeviceFactors = async () => {
  if (!deviceId.value) {
    deviceFactorCodes.value = []
    return
  }
  try {
    let res = await getDeviceDataByType(deviceId.value, 'hourly')
    let data = res.data || []
    if (data.length === 0) {
      res = await getDeviceDataByType(deviceId.value, 'minutely')
      data = res.data || []
    }
    deviceFactorCodes.value = [...new Set(data.map(d => d.factorCode))]
  } catch {
    deviceFactorCodes.value = []
  }
}

const onDeviceChange = () => {
  factorCodes.value = []
  loadDeviceFactors()
  loadData()
}

const formatTimeLabel = (d) => {
  if (typeof d.time === 'string') {
    const t = d.time.replace('T', ' ').replace(/^\d{4}-/, '')
    return t.substring(0, 11)
  }
  return d.time
}

const loadData = async () => {
  if (!deviceId.value || factorCodes.value.length === 0) {
    if (chart) { chart.clear(); chart.setOption({ series: [] }) }
    seriesMap.value = new Map()
    return
  }

  const params = { dataType: dataType.value, hours: hours.value }
  const requests = factorCodes.value.map(code =>
    getDeviceTrend(deviceId.value, { ...params, factorCode: code })
  )

  try {
    const results = await Promise.all(requests)
    await nextTick()
    if (!chartRef.value) return

    if (!chart) chart = echarts.init(chartRef.value)

    const newSeriesMap = new Map()
    const allXData = new Set()
    const series = []

    results.forEach((res, i) => {
      const code = factorCodes.value[i]
      const data = res.data || []
      const factor = props.factors.find(f => f.code === code)
      const label = factor ? `${factor.name}(${factor.unit || ''})` : code
      const colorIndex = i

      newSeriesMap.set(code, { label, colorIndex })

      if (data.length > 0) {
        data.forEach(d => allXData.add(formatTimeLabel(d)))
      }

      const markLineData = []
      if (factor && factor.alarmUpper != null) {
        markLineData.push({
          yAxis: factor.alarmUpper, name: '上限',
          lineStyle: { color: '#f56c6c', type: 'dashed', width: 1 },
          label: { formatter: '{c}', position: 'end', fontSize: 10 }
        })
      }
      if (factor && factor.alarmLower != null) {
        markLineData.push({
          yAxis: factor.alarmLower, name: '下限',
          lineStyle: { color: '#e6a23c', type: 'dashed', width: 1 },
          label: { formatter: '{c}', position: 'end', fontSize: 10 }
        })
      }

      series.push({
        type: 'line',
        name: label,
        data: data.map(d => d.value),
        smooth: true,
        lineStyle: { width: 2 },
        itemStyle: { color: colorPalette[colorIndex % colorPalette.length] },
        markLine: markLineData.length > 0 ? { data: markLineData, silent: true, symbol: 'none' } : undefined,
        emphasis: { focus: 'series' }
      })
    })

    seriesMap.value = newSeriesMap

    const xData = [...allXData].sort()
    const labelInterval = Math.max(1, Math.floor(xData.length / 3))

    chart.setOption({
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'cross' }
      },
      legend: {
        data: series.map(s => s.name),
        type: 'scroll',
        bottom: 0
      },
      xAxis: {
        type: 'category',
        data: xData,
        axisLabel: { rotate: 0, fontSize: 11, interval: labelInterval }
      },
      yAxis: { type: 'value', nameTextStyle: { fontSize: 12 } },
      series,
      grid: { left: 80, right: 30, bottom: factorCodes.value.length > 1 ? 50 : 30, top: 20 },
      dataZoom: [{ type: 'inside' }, { type: 'slider', bottom: factorCodes.value.length > 1 ? 25 : 5 }]
    }, true)
  } catch (e) { console.error(e) }
}

const open = (devId, facCode, type) => {
  deviceId.value = devId
  factorCodes.value = facCode ? [facCode] : []
  dataType.value = type || 'realtime'
  hours.value = 24
  loadDeviceFactors().then(() => nextTick(() => loadData()))
}

const resetChart = () => {
  loadData()
}

onUnmounted(() => { if (chart) chart.dispose() })

defineExpose({ open })
</script>

<style scoped>
.trend-filter {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
}
</style>
