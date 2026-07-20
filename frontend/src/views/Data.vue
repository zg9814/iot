<template>
  <div class="data-page">
    <el-tabs v-model="activeTab">
      <el-tab-pane label="最新数据" name="realtime">
        <el-card>
          <div class="filter-bar">
            <el-select v-model="rt.selectedDevice" placeholder="选择设备" clearable filterable style="width: 240px" @change="onRealtimeDeviceChange">
              <el-option v-for="d in storeDevices" :key="d.id" :label="d.name" :value="d.id" />
            </el-select>
            <el-radio-group v-model="rt.dataType" @change="reloadRealtimeData" style="margin-left: 16px">
              <el-radio-button value="realtime">最新数据</el-radio-button>
              <el-radio-button value="minutely">分钟数据</el-radio-button>
              <el-radio-button value="hourly">小时数据</el-radio-button>
            </el-radio-group>
            <el-tag v-if="rt.lastRefresh" type="info" style="margin-left: auto">
              最后刷新: {{ rt.lastRefresh }}
            </el-tag>
          </div>

          <div v-if="quality" class="quality-strip" v-loading="qualityLoading">
            <div class="quality-item quality-state">
              <span class="quality-label">运行质量</span>
              <el-tag :type="qualityStatusType[quality.overallStatus] || 'info'" size="small">
                {{ qualityStatusText[quality.overallStatus] || quality.overallStatus }}
              </el-tag>
            </div>
            <div class="quality-item">
              <span class="quality-label">数据延迟</span>
              <strong>{{ quality.delayMinutes == null ? '-' : quality.delayMinutes + ' 分钟' }}</strong>
            </div>
            <div class="quality-item">
              <span class="quality-label">时间完整率</span>
              <strong>{{ formatRate(quality.completenessRate) }}</strong>
            </div>
            <div class="quality-item">
              <span class="quality-label">因子覆盖率</span>
              <strong>{{ formatRate(quality.factorCoverageRate) }}</strong>
            </div>
            <div class="quality-item">
              <span class="quality-label">有效率</span>
              <strong>{{ formatRate(quality.validityRate) }}</strong>
            </div>
            <div v-if="abnormalFlagText" class="quality-item quality-flags">
              <span class="quality-label">异常标志</span>
              <strong>{{ abnormalFlagText }}</strong>
            </div>
            <div v-if="manualReviewText" class="quality-item quality-flags">
              <span class="quality-label">人工审核</span>
              <strong>{{ manualReviewText }}</strong>
            </div>
            <el-button text type="primary" class="quality-detail-button" @click="qualityDialogVisible = true">
              <el-icon><DataAnalysis /></el-icon>因子明细
            </el-button>
            <el-button v-if="canCreateTask && userRole !== 'user' && quality.overallStatus !== 'good'" type="warning" plain @click="createTaskFromQuality">
              <el-icon><Tools /></el-icon>生成运维任务
            </el-button>
          </div>

          <div v-if="isAmbientAirDevice" class="air-quality-strip" v-loading="airQualityLoading">
            <template v-if="airQuality">
              <div class="aqi-overview">
                <span class="quality-label">空气质量指数</span>
                <div class="aqi-value-line">
                  <strong class="aqi-badge" :style="aqiBadgeStyle(airQuality)">
                    {{ airQuality.publishable ? airQuality.aqi : 'NA' }}
                  </strong>
                  <span>{{ airQuality.publishable ? airQuality.category : '数据不足' }}</span>
                </div>
              </div>
              <div class="quality-item">
                <span class="quality-label">空气质量级别</span>
                <strong>{{ airQuality.level ? `${airQuality.level}级` : '-' }}</strong>
              </div>
              <div class="quality-item air-primary-pollutants">
                <span class="quality-label">首要污染物</span>
                <strong>{{ airQuality.primaryPollutants?.join('、') || '-' }}</strong>
              </div>
              <div class="quality-item">
                <span class="quality-label">指标完整性</span>
                <strong>{{ airQuality.validFactorCount }} / {{ airQuality.expectedFactorCount }}</strong>
              </div>
              <div class="quality-item">
                <span class="quality-label">报告时间</span>
                <strong>{{ formatDateTime(airQuality.evaluatedAt) }}</strong>
              </div>
              <el-button text type="primary" class="air-detail-button" @click="openAirQualityDialog">
                <el-icon><DataAnalysis /></el-icon>AQI明细
              </el-button>
            </template>
            <el-empty v-else description="暂无空气质量指数" :image-size="38" />
          </div>

          <div v-if="isSurfaceWaterDevice" class="water-assessment-strip" v-loading="waterQualityLoading">
            <template v-if="waterQuality">
              <div class="quality-item quality-state">
                <span class="quality-label">水质类别</span>
                <div class="water-class-value">
                  <el-tag :type="waterClassType(waterQuality.currentClassRank)" size="small">
                    {{ waterQuality.currentClass || '暂无数据' }}
                  </el-tag>
                  <strong>{{ waterQuality.qualitativeStatus }}</strong>
                </div>
              </div>
              <div class="quality-item">
                <span class="quality-label">水体类型</span>
                <strong>{{ waterQuality.waterBodyTypeName || '-' }}</strong>
              </div>
              <div class="quality-item">
                <span class="quality-label">目标类别</span>
                <strong>{{ waterQuality.targetClass || '-' }}</strong>
              </div>
              <div class="quality-item">
                <span class="quality-label">达标判定</span>
                <el-tag :type="waterComplianceType[waterQuality.complianceStatus] || 'info'" size="small">
                  {{ waterComplianceText[waterQuality.complianceStatus] || waterQuality.complianceStatus || '-' }}
                </el-tag>
              </div>
              <div class="quality-item">
                <span class="quality-label">参评覆盖</span>
                <strong>{{ waterQuality.evaluatedFactorCount }} / {{ waterQuality.expectedFactorCount }}（{{ formatRate(waterQuality.coverageRate) }}）</strong>
              </div>
              <div class="quality-item water-limiting-factors">
                <span class="quality-label">限制因子</span>
                <strong>{{ waterQuality.limitingFactors?.join('、') || '-' }}</strong>
              </div>
              <div v-if="waterQuality.nutritionApplicable" class="quality-item">
                <span class="quality-label">营养状态</span>
                <el-tag :type="nutritionStatusType(waterQuality.nutritionStatus)" size="small">
                  {{ waterQuality.nutritionStatus || '暂无数据' }}
                </el-tag>
              </div>
              <div v-if="waterQuality.nutritionApplicable" class="quality-item">
                <span class="quality-label">综合营养指数</span>
                <strong>{{ waterQuality.trophicLevelIndex ?? '-' }}</strong>
              </div>
              <div v-if="waterQuality.nutritionApplicable" class="quality-item">
                <span class="quality-label">营养参评</span>
                <strong>{{ waterQuality.nutritionFactorCount }} / {{ waterQuality.nutritionExpectedFactorCount }}（{{ formatRate(waterQuality.nutritionCoverageRate) }}）</strong>
              </div>
              <el-button text type="primary" class="water-detail-button" @click="waterQualityDialogVisible = true">
                <el-icon><DataAnalysis /></el-icon>评价明细
              </el-button>
            </template>
            <el-empty v-else description="暂无水质评价结果" :image-size="38" />
          </div>

          <el-table :data="rt.realtimeData" stripe style="margin-top: 16px" v-loading="rt.loading">
            <el-table-column prop="factorName" label="因子名称" width="120" />
            <el-table-column label="数值">
              <template #default="{ row }">
                <span :class="{ 'value-alarm': rt.isAlarm(row) }">
                  {{ row.value !== undefined && row.value !== null ? row.value : '-' }}
                </span>
                <div v-if="row.value == null && row.originalValue != null" class="cell-sub">原始 {{ row.originalValue }}（不参与统计）</div>
              </template>
            </el-table-column>
            <el-table-column prop="unit" label="单位" width="100" />
            <el-table-column prop="flag" label="标记" width="80">
              <template #default="{ row }">
                <el-tag :type="rt.flagType(row.flag)" size="small">{{ rt.flagText(row.flag) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="alarmUpper" label="上限" width="100" />
            <el-table-column prop="alarmLower" label="下限" width="100" />
            <el-table-column label="数据时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.dataTime) }}</template>
            </el-table-column>
            <el-table-column label="趋势" width="80">
              <template #default="{ row }">
                <el-button v-if="row.value !== undefined" type="primary" link size="small" @click="openTrend(row)">
                  查看
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="历史查询" name="history">
        <el-card>
          <div class="filter-bar">
            <el-select v-model="hist.historyDevice" placeholder="选择设备" clearable filterable style="width: 200px" @change="onHistoryDeviceChange()">
              <el-option v-for="d in storeDevices" :key="d.id" :label="d.name" :value="d.id" />
            </el-select>
            <el-select v-model="hist.historyFactor" placeholder="选择因子" clearable style="width: 160px; margin-left: 12px">
              <el-option v-for="f in historyFactors" :key="f.code" :label="f.name" :value="f.code" />
            </el-select>
            <el-select v-model="hist.historyDataType" style="width: 140px; margin-left: 12px">
              <el-option label="实时" value="realtime" />
              <el-option label="分钟" value="minutely" />
              <el-option label="小时" value="hourly" />
              <el-option label="8小时滑动" value="rolling_8h" />
              <el-option label="日评价" value="daily_eval" />
              <el-option label="日" value="daily" />
            </el-select>
            <el-select v-model="hist.historyReviewStatus" clearable placeholder="审核状态" style="width: 140px; margin-left: 12px">
              <el-option label="未审核" value="unreviewed" />
              <el-option label="确认有效" value="valid" />
              <el-option label="判定无效" value="invalid" />
              <el-option label="规范修正" value="corrected" />
            </el-select>
            <el-date-picker v-model="hist.historyTimeRange" type="datetimerange" range-separator="至" start-placeholder="开始时间" end-placeholder="结束时间" style="margin-left: 12px" />
            <el-button type="primary" style="margin-left: 12px" @click="hist.loadHistoryData()">查询</el-button>
            <el-button @click="handleExportCSV()">导出CSV</el-button>
          </div>

          <div class="export-bar">
            <el-divider content-position="left">报表导出</el-divider>
            <el-select v-model="exp.exportDevice" placeholder="选择设备" clearable filterable style="width: 200px">
              <el-option v-for="d in storeDevices" :key="d.id" :label="d.name" :value="d.id" />
            </el-select>
            <el-button type="success" style="margin-left: 12px" @click="exp.doExportDaily()">
              <el-icon><Download /></el-icon> 日报
            </el-button>
            <el-button type="warning" style="margin-left: 8px" @click="exp.doExportWeekly()">
              <el-icon><Download /></el-icon> 周报
            </el-button>
            <el-button type="primary" style="margin-left: 8px" @click="exp.doExportMonthly()">
              <el-icon><Download /></el-icon> 月报
            </el-button>
          </div>

          <el-table :data="hist.historyData" stripe style="margin-top: 16px" v-loading="hist.historyLoading">
            <el-table-column label="因子" width="150">
              <template #default="{ row }">{{ getHistoryFactorName(row.factorCode) }}</template>
            </el-table-column>
            <el-table-column label="监测值" min-width="125">
              <template #default="{ row }">
                <strong>{{ row.value ?? '-' }}</strong>
                <div v-if="row.reviewStatus === 'corrected'" class="cell-sub">原始 {{ row.originalValue ?? '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="flag" label="标记" width="80">
              <template #default="{ row }">
                <el-tag :type="rt.flagType(row.flag)" size="small">{{ rt.flagText(row.flag) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="类型" width="110">
              <template #default="{ row }">{{ dataTypeText(row.dataType) }}</template>
            </el-table-column>
            <el-table-column prop="statType" label="统计类型" width="100" />
            <el-table-column label="有效性审核" width="120">
              <template #default="{ row }">
                <el-tag :type="reviewStatusType[row.reviewStatus] || 'info'" size="small">{{ reviewStatusText[row.reviewStatus] || '未审核' }}</el-tag>
                <div v-if="row.reviewerName" class="cell-sub">{{ row.reviewerName }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="reviewReason" label="审核原因" min-width="180" show-overflow-tooltip />
            <el-table-column v-if="isDerivedEvaluationType(hist.historyDataType)" prop="sampleCount" label="有效样本" width="90" />
            <el-table-column v-if="isDerivedEvaluationType(hist.historyDataType)" label="统计窗口" min-width="310">
              <template #default="{ row }">
                {{ formatDateTime(row.windowStart) }} 至 {{ formatDateTime(row.windowEnd) }}
              </template>
            </el-table-column>
            <el-table-column v-if="isDerivedEvaluationType(hist.historyDataType)" prop="calculationBasis" label="统计依据" min-width="300" show-overflow-tooltip />
            <el-table-column label="数据时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.dataTime) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="145" fixed="right">
              <template #default="{ row }">
                <el-button v-if="isAdmin" type="primary" link :icon="EditPen" @click="openDataReview(row)">审核</el-button>
                <el-button v-if="row.reviewedAt" link :icon="Tickets" @click="openReviewHistory(row)">记录</el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            v-if="hist.historyTotal > 0"
            style="margin-top: 16px; justify-content: flex-end"
            :current-page="hist.historyPage"
            :page-size="hist.historyPageSize"
            :total="hist.historyTotal"
            layout="total, prev, pager, next"
            @current-change="hist.handlePageChange"
          />
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="因子配置" name="factor">
        <el-card>
          <div class="filter-bar">
            <el-input v-model="fac.keyword" placeholder="搜索因子" clearable style="width: 200px" @clear="fac.loadFactors()" @keyup.enter="fac.loadFactors()" />
            <el-select v-model="fac.deviceType" placeholder="设备类型" clearable style="width: 140px; margin-left: 12px" @change="fac.loadFactors()">
              <el-option label="空气" value="air" />
              <el-option label="水质" value="water" />
              <el-option label="噪声" value="noise" />
            </el-select>
            <el-button v-if="isAdmin" type="primary" style="margin-left: auto" @click="fac.showDialog()">新增因子</el-button>
          </div>

          <el-table :data="fac.factors" stripe style="margin-top: 16px" v-loading="fac.loading">
            <el-table-column prop="code" label="编码" width="120" />
            <el-table-column prop="name" label="名称" />
            <el-table-column prop="unit" label="单位" width="100" />
            <el-table-column prop="deviceType" label="设备类型" width="100">
              <template #default="{ row }">{{ deviceTypeMap[row.deviceType] || row.deviceType }}</template>
            </el-table-column>
            <el-table-column prop="alarmUpper" label="上限" width="100" />
            <el-table-column prop="alarmLower" label="下限" width="100" />
            <el-table-column prop="enabled" label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{ row.enabled ? '启用' : '禁用' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="140">
              <template #default="{ row }">
                <el-button v-if="isAdmin" type="primary" link size="small" @click="fac.showDialog(row)">编辑</el-button>
                <el-button v-if="isAdmin" type="danger" link size="small" @click="fac.remove(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            v-if="fac.total > 0"
            style="margin-top: 16px; justify-content: flex-end"
            :current-page="fac.page"
            :page-size="fac.pageSize"
            :total="fac.total"
            layout="total, prev, pager, next"
            @current-change="fac.handlePageChange"
          />
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <!-- Trend Dialog -->
    <el-dialog v-model="trendVisible" title="趋势图" width="1080px" destroy-on-close>
      <TrendChart ref="trendChartRef" :devices="storeDevices" :factors="fac.allFactors" />
    </el-dialog>

    <el-dialog v-model="qualityDialogVisible" title="数据质量明细" width="1120px">
      <div v-if="quality?.qualityBasis" class="quality-basis">{{ quality.qualityBasis }}</div>
      <el-table :data="quality?.factors || []" stripe max-height="520">
        <el-table-column prop="factorName" label="因子" min-width="130" />
        <el-table-column prop="factorCode" label="编码" width="120" />
        <el-table-column label="收到时段" width="100">
          <template #default="{ row }">{{ row.receivedBuckets }} / {{ row.expectedBuckets ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="期望周期" width="100">
          <template #default="{ row }">{{ row.expectedIntervalMinutes == null ? '-' : row.expectedIntervalMinutes < 60 ? row.expectedIntervalMinutes + '分钟' : row.expectedIntervalMinutes / 60 + '小时' }}</template>
        </el-table-column>
        <el-table-column label="完整率" width="90">
          <template #default="{ row }">{{ formatRate(row.completenessRate) }}</template>
        </el-table-column>
        <el-table-column label="有效率" width="90">
          <template #default="{ row }">{{ formatRate(row.validityRate) }}</template>
        </el-table-column>
        <el-table-column label="异常标志" min-width="150">
          <template #default="{ row }">{{ formatAbnormalFlags(row.flagCounts) || '-' }}</template>
        </el-table-column>
        <el-table-column label="人工审核" min-width="150">
          <template #default="{ row }">{{ formatReviewCounts(row.reviewStatusCounts) || '-' }}</template>
        </el-table-column>
        <el-table-column label="延迟" width="105">
          <template #default="{ row }"><el-tag :type="freshnessType[row.freshnessStatus] || 'info'" size="small">{{ freshnessText[row.freshnessStatus] || '-' }}<span v-if="row.delayMinutes != null"> {{ row.delayMinutes }}分</span></el-tag></template>
        </el-table-column>
        <el-table-column label="最新数据" width="170">
          <template #default="{ row }">{{ formatDateTime(row.latestDataTime) }}</template>
        </el-table-column>
        <el-table-column prop="requirementSource" label="判定依据" min-width="220" show-overflow-tooltip />
      </el-table>
    </el-dialog>

    <el-dialog v-model="airQualityDialogVisible" title="空气质量指数明细" width="1120px">
      <el-tabs v-model="airReportType" @tab-change="onAirReportTypeChange">
        <el-tab-pane label="实时报" name="realtime" />
        <el-tab-pane label="日报" name="daily" />
      </el-tabs>
      <div v-loading="airDialogLoading">
        <div v-if="activeAirQuality?.calculationBasis" class="quality-basis">
          {{ activeAirQuality.calculationBasis }}
        </div>
        <div v-if="activeAirQuality" class="air-dialog-summary">
          <span>报告类型：{{ activeAirQuality.reportTypeName }}</span>
          <span>评价时间：{{ formatDateTime(activeAirQuality.evaluatedAt) }}</span>
          <span>AQI：{{ activeAirQuality.publishable ? activeAirQuality.aqi : 'NA' }}</span>
          <span>类别：{{ activeAirQuality.category || '数据不足' }}</span>
          <span>首要污染物：{{ activeAirQuality.primaryPollutants?.join('、') || '-' }}</span>
          <span>有效指标：{{ activeAirQuality.validFactorCount }} / {{ activeAirQuality.expectedFactorCount }}</span>
        </div>
        <el-table :data="activeAirQuality?.factors || []" stripe max-height="520">
          <el-table-column prop="factorName" label="污染物" min-width="120" />
          <el-table-column prop="factorCode" label="编码" width="105" />
          <el-table-column label="评价浓度" width="130">
            <template #default="{ row }">{{ formatAirConcentration(row) }}</template>
          </el-table-column>
          <el-table-column prop="iaqi" label="IAQI" width="80" />
          <el-table-column label="数据状态" width="100">
            <template #default="{ row }">
              <el-tag :type="airDataStatusType[row.dataStatus] || 'info'" size="small">
                {{ airDataStatusText[row.dataStatus] || row.dataStatus || '-' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="statType" label="统计类型" width="100" />
          <el-table-column prop="sampleCount" label="有效样本" width="90" />
          <el-table-column label="数据时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.dataTime) }}</template>
          </el-table-column>
          <el-table-column prop="calculationBasis" label="数据统计依据" min-width="260" show-overflow-tooltip />
        </el-table>
        <div v-if="activeAirQuality?.missingFactors?.length" class="air-missing-note">
          缺测或无效指标：{{ activeAirQuality.missingFactors.join('、') }}
        </div>
      </div>
    </el-dialog>

    <el-dialog v-model="waterQualityDialogVisible" title="水质类别评价明细" width="1120px">
      <div v-if="waterQuality?.evaluationBasis" class="quality-basis">
        {{ waterQuality.evaluationBasis }}
      </div>
      <div v-if="waterQuality" class="water-dialog-summary">
        <span>评价时间：{{ formatDateTime(waterQuality.evaluatedAt) }}</span>
        <span>当前类别：{{ waterQuality.currentClass || '-' }}</span>
        <span>目标类别：{{ waterQuality.targetClass || '-' }}</span>
        <span>参评覆盖：{{ formatRate(waterQuality.coverageRate) }}</span>
      </div>
      <el-table :data="waterQuality?.factors || []" stripe max-height="520">
        <el-table-column prop="factorName" label="参评因子" min-width="130" />
        <el-table-column prop="factorCode" label="编码" width="110" />
        <el-table-column label="监测值" width="130">
          <template #default="{ row }">{{ formatWaterValue(row) }}</template>
        </el-table-column>
        <el-table-column label="数据状态" width="100">
          <template #default="{ row }">
            <el-tag :type="waterDataStatusType[row.dataStatus] || 'info'" size="small">
              {{ waterDataStatusText[row.dataStatus] || row.dataStatus || '-' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="数据龄" width="90">
          <template #default="{ row }">{{ formatAge(row.ageMinutes) }}</template>
        </el-table-column>
        <el-table-column label="目标限值" min-width="150">
          <template #default="{ row }">{{ formatWaterTarget(row) }}</template>
        </el-table-column>
        <el-table-column label="单因子类别" width="110">
          <template #default="{ row }">
            <el-tag v-if="row.waterClass" :type="waterClassType(row.classRank)" size="small">{{ row.waterClass }}</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="目标判定" width="90">
          <template #default="{ row }">
            <el-tag v-if="row.meetsTarget === true" type="success" size="small">达标</el-tag>
            <el-tag v-else-if="row.meetsTarget === false" type="danger" size="small">超标</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="数据时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.dataTime) }}</template>
        </el-table-column>
      </el-table>
      <template v-if="waterQuality?.nutritionApplicable">
        <el-divider content-position="left">湖库营养状态评价</el-divider>
        <div v-if="waterQuality.nutritionBasis" class="quality-basis">{{ waterQuality.nutritionBasis }}</div>
        <div class="water-dialog-summary">
          <span>综合营养指数：{{ waterQuality.trophicLevelIndex ?? '-' }}</span>
          <span>营养状态：{{ waterQuality.nutritionStatus || '-' }}</span>
          <span>参评覆盖：{{ waterQuality.nutritionFactorCount }} / {{ waterQuality.nutritionExpectedFactorCount }}</span>
        </div>
        <el-table :data="waterQuality.nutritionFactors || []" stripe max-height="420">
          <el-table-column prop="factorName" label="营养指标" min-width="140" />
          <el-table-column prop="factorCode" label="编码" width="110" />
          <el-table-column label="监测值" width="145">
            <template #default="{ row }">{{ formatWaterValue(row) }}</template>
          </el-table-column>
          <el-table-column label="换算值" width="145">
            <template #default="{ row }">{{ formatNutritionCalculation(row) }}</template>
          </el-table-column>
          <el-table-column label="数据状态" width="100">
            <template #default="{ row }">
              <el-tag :type="waterDataStatusType[row.dataStatus] || 'info'" size="small">
                {{ waterDataStatusText[row.dataStatus] || row.dataStatus || '-' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="单项指数" width="100">
            <template #default="{ row }">{{ row.parameterIndex ?? '-' }}</template>
          </el-table-column>
          <el-table-column label="归一权重" width="100">
            <template #default="{ row }">{{ formatWeight(row.normalizedWeight) }}</template>
          </el-table-column>
          <el-table-column label="数据龄" width="95">
            <template #default="{ row }">{{ formatAge(row.ageMinutes) }}</template>
          </el-table-column>
          <el-table-column label="数据时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.dataTime) }}</template>
          </el-table-column>
        </el-table>
      </template>
    </el-dialog>

    <el-dialog v-model="dataReviewVisible" title="监测数据有效性审核" width="650px" destroy-on-close>
      <div v-if="reviewTarget" class="review-context">
        <strong>{{ getHistoryFactorName(reviewTarget.factorCode) }}</strong>
        <span>原始值 {{ reviewTarget.originalValue ?? '-' }}</span>
        <span>设备标志 {{ rt.flagText(reviewTarget.flag) }}</span>
        <span>{{ formatDateTime(reviewTarget.dataTime) }}</span>
      </div>
      <el-form label-width="95px">
        <el-form-item label="审核结论">
          <el-radio-group v-model="reviewForm.decision">
            <el-radio-button value="valid">确认有效</el-radio-button>
            <el-radio-button value="invalid">判定无效</el-radio-button>
            <el-radio-button value="corrected" :disabled="!correctionAvailable">规范修正</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="reviewForm.decision === 'invalid'" label="无效原因" required>
          <el-select v-model="reviewForm.reasonCode" style="width:100%">
            <el-option v-for="item in invalidReasonOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="reviewForm.decision === 'corrected'" label="统计使用值">
          <strong>{{ correctionValue }} {{ reviewTargetUnit }}</strong>
        </el-form-item>
        <el-form-item v-if="reviewForm.decision === 'corrected'" label="零点质控" required>
          <el-select v-model="reviewForm.qcRecordId" filterable placeholder="选择前后24小时内通过的零点检查" style="width:100%">
            <el-option v-for="item in reviewQcOptions" :key="item.id" :label="reviewQcLabel(item)" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="审核说明" :required="reviewForm.decision === 'invalid'">
          <el-input v-model="reviewForm.reason" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer><el-button @click="dataReviewVisible=false">取消</el-button><el-button type="primary" :loading="reviewSaving" @click="saveDataReview">提交审核</el-button></template>
    </el-dialog>

    <el-dialog v-model="reviewHistoryVisible" title="有效性审核记录" width="900px">
      <el-table :data="reviewHistory" v-loading="reviewHistoryLoading" stripe max-height="500">
        <el-table-column label="结论" width="105"><template #default="{ row }"><el-tag :type="reviewStatusType[row.reviewStatus] || 'info'" size="small">{{ reviewStatusText[row.reviewStatus] || row.reviewStatus }}</el-tag></template></el-table-column>
        <el-table-column prop="originalValue" label="原始值" width="100" />
        <el-table-column prop="reviewedValue" label="统计使用值" width="110" />
        <el-table-column label="原因类别" width="125"><template #default="{ row }">{{ reasonCodeText[row.reasonCode] || row.reasonCode || '-' }}</template></el-table-column>
        <el-table-column prop="reason" label="审核说明" min-width="220" show-overflow-tooltip />
        <el-table-column prop="qcRecordId" label="质控记录" width="95" />
        <el-table-column prop="reviewerName" label="审核人" width="100" />
        <el-table-column label="审核时间" width="170"><template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template></el-table-column>
      </el-table>
    </el-dialog>

    <!-- Factor Dialog -->
    <el-dialog v-model="fac.dialogVisible" :title="fac.form.id ? '编辑因子' : '新增因子'" width="500px">
      <el-form ref="fac.formRef" :model="fac.form" :rules="fac.rules" label-width="80px">
        <el-form-item label="编码"><el-input v-model="fac.form.code" /></el-form-item>
        <el-form-item label="名称"><el-input v-model="fac.form.name" /></el-form-item>
        <el-form-item label="单位"><el-input v-model="fac.form.unit" /></el-form-item>
        <el-form-item label="设备类型">
          <el-select v-model="fac.form.deviceType">
            <el-option label="空气" value="air" />
            <el-option label="水质" value="water" />
            <el-option label="噪声" value="noise" />
          </el-select>
        </el-form-item>
        <el-form-item label="上限"><el-input-number v-model="fac.form.alarmUpper" :precision="2" /></el-form-item>
        <el-form-item label="下限"><el-input-number v-model="fac.form.alarmLower" :precision="2" /></el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="fac.form.enabled" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="fac.dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="fac.save()">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, ref, reactive, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { DataAnalysis, Download, EditPen, Tickets, Tools } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import { ElMessageBox } from 'element-plus/es/components/message-box/index.mjs'
import { useRealtime } from '../composables/useRealtime'
import { useHistory } from '../composables/useHistory'
import { useExport } from '../composables/useExport'
import { useFactors } from '../composables/useFactors'
import { useDeviceStore } from '../stores/device'
import { formatDateTime } from '../utils/format'
import { useAuth } from '../utils/auth'
import { createQualityTask, getAirQualityIndex, getDeviceDataByType, getDeviceDataReviews, getDeviceQuality, getQcRecords, getWaterQualityAssessment, reviewDeviceData } from '../api'
import TrendChart from '../components/TrendChart.vue'

const { isAdmin, userRole, canCreateTask } = useAuth()
const dataTypeText = (type) => ({
  realtime: '实时', minutely: '分钟', hourly: '小时', rolling_8h: '8小时滑动', daily_eval: '日评价', daily: '日'
}[type] || type || '-')
const isDerivedEvaluationType = (type) => ['rolling_8h', 'daily_eval'].includes(type)

const route = useRoute()
const router = useRouter()
const activeTab = ref('realtime')

const deviceStore = useDeviceStore()
const { list: storeDevices } = storeToRefs(deviceStore)

const deviceTypeMap = { air: '空气', water: '水质', noise: '噪声' }
const deviceFactorCodes = ref([])
const deviceFactorOptions = ref([])

const fac = reactive(useFactors())
const rt = reactive(useRealtime())
const hist = reactive(useHistory())
const exp = reactive(useExport())
const quality = ref(null)
const qualityLoading = ref(false)
const qualityDialogVisible = ref(false)
const dataReviewVisible = ref(false)
const reviewSaving = ref(false)
const reviewTarget = ref(null)
const reviewQcOptions = ref([])
const reviewForm = reactive({ decision: 'valid', reasonCode: '', reason: '', qcRecordId: null })
const reviewHistoryVisible = ref(false)
const reviewHistoryLoading = ref(false)
const reviewHistory = ref([])
const reviewStatusText = { unreviewed: '未审核', valid: '确认有效', invalid: '判定无效', corrected: '规范修正' }
const reviewStatusType = { unreviewed: 'info', valid: 'success', invalid: 'danger', corrected: 'warning' }
const invalidReasonOptions = [
  { label: '维护保养', value: 'maintenance' },
  { label: '检查或校准', value: 'calibration' },
  { label: '仪器故障', value: 'fault' },
  { label: '启动预热', value: 'warmup' },
  { label: '零点/跨度漂移超限', value: 'drift_exceeded' },
  { label: '电源故障', value: 'power_failure' },
  { label: '采水/采样故障', value: 'sample_failure' },
  { label: '质控未通过', value: 'qc_failed' },
  { label: '其他', value: 'other' }
]
const reasonCodeText = Object.fromEntries(invalidReasonOptions.map(item => [item.value, item.label]))
reasonCodeText.controlled_zero_correction = '受控零值修正'
const zeroCorrectionValues = { a21026: 0.003, a21004: 0.002, a21005: 0.3, a21007: 0.002, a05024: 0.002 }
const reviewDevice = computed(() => storeDevices.value.find(item => item.id === hist.historyDevice))
const correctionAvailable = computed(() => {
  const row = reviewTarget.value
  const device = reviewDevice.value
  const ambient = device?.monitoringMode === 'ambient_air' || (!device?.monitoringMode && device?.type === 'air')
  return ambient && row?.flag === 'N' && row?.originalValue != null && Number(row.originalValue) <= 0
    && zeroCorrectionValues[row?.factorCode] != null && !isDerivedEvaluationType(row?.dataType)
})
const correctionValue = computed(() => zeroCorrectionValues[reviewTarget.value?.factorCode] ?? '-')
const reviewTargetUnit = computed(() => historyFactors.value.find(item => item.code === reviewTarget.value?.factorCode)?.unit
  || fac.allFactors.find(item => item.code === reviewTarget.value?.factorCode)?.unit || '')
const reviewQcLabel = item => `#${item.id} ${formatDateTime(item.performedAt)} · ${item.operatorName || '质控人员'}`
const waterQuality = ref(null)
const waterQualityLoading = ref(false)
const waterQualityDialogVisible = ref(false)
const airQuality = ref(null)
const airDailyQuality = ref(null)
const airQualityLoading = ref(false)
const airDailyLoading = ref(false)
const airQualityDialogVisible = ref(false)
const airReportType = ref('realtime')
let qualityTimer = null
const qualityStatusText = { good: '良好', warning: '关注', critical: '异常' }
const qualityStatusType = { good: 'success', warning: 'warning', critical: 'danger' }
const freshnessText = { normal: '正常', delayed: '延迟', stale: '过期', no_data: '无数据' }
const freshnessType = { normal: 'success', delayed: 'warning', stale: 'danger', no_data: 'danger' }
const flagNameMap = { D: '故障', C: '校准', M: '维护', T: '超量程', Td: '工况故障', unknown: '未知' }
const formatRate = (value) => value == null ? '-' : `${Number(value).toFixed(2)}%`
const formatAbnormalFlags = (counts = {}) => Object.entries(counts)
  .filter(([flag, count]) => flag !== 'N' && count > 0)
  .map(([flag, count]) => `${flagNameMap[flag] || flag} ${count}`)
  .join('，')
const abnormalFlagText = computed(() => formatAbnormalFlags(quality.value?.flagCounts))
const formatReviewCounts = (counts = {}) => Object.entries(counts)
  .filter(([status, count]) => status !== 'unreviewed' && count > 0)
  .map(([status, count]) => `${reviewStatusText[status] || status} ${count}`)
  .join('，')
const manualReviewText = computed(() => formatReviewCounts(quality.value?.reviewStatusCounts))
const selectedRealtimeDevice = computed(() => storeDevices.value.find(device => device.id === rt.selectedDevice))
const isAmbientAirDevice = computed(() => {
  const device = selectedRealtimeDevice.value
  if (!device) return false
  if (device.monitoringMode) return device.monitoringMode === 'ambient_air'
  return device.type === 'air'
})
const activeAirQuality = computed(() => airReportType.value === 'daily' ? airDailyQuality.value : airQuality.value)
const airDialogLoading = computed(() => airReportType.value === 'daily' ? airDailyLoading.value : airQualityLoading.value)
const isSurfaceWaterDevice = computed(() => {
  const device = selectedRealtimeDevice.value
  if (!device) return false
  if (device.monitoringMode) return device.monitoringMode === 'surface_water'
  return device.type === 'water'
})
const waterComplianceText = { compliant: '达标', non_compliant: '未达标', no_data: '暂无数据' }
const waterComplianceType = { compliant: 'success', non_compliant: 'danger', no_data: 'info' }
const waterDataStatusText = { valid: '有效', stale: '已过期', invalid: '无效', no_data: '无数据' }
const waterDataStatusType = { valid: 'success', stale: 'warning', invalid: 'danger', no_data: 'info' }
const airDataStatusText = { valid: '有效', stale: '已过期', invalid: '无效', no_data: '无数据' }
const airDataStatusType = { valid: 'success', stale: 'warning', invalid: 'danger', no_data: 'info' }
const aqiBadgeStyle = (assessment) => ({
  backgroundColor: assessment?.publishable ? assessment.colorHex : '#909399',
  color: assessment?.colorName === '黄色' ? '#303133' : '#fff'
})
const formatAirConcentration = (row) => row.concentration == null
  ? '-'
  : `${row.concentration} ${row.concentrationUnit || ''}`
const nutritionStatusType = (status) => {
  if (status === '贫营养' || status === '中营养') return 'success'
  if (status === '轻度富营养') return 'warning'
  if (status === '中度富营养' || status === '重度富营养') return 'danger'
  return 'info'
}
const waterClassType = (rank) => {
  if (rank == null) return 'info'
  if (rank <= 2) return 'success'
  if (rank === 3) return 'primary'
  if (rank === 4) return 'warning'
  return 'danger'
}
const formatAge = (minutes) => {
  if (minutes == null) return '-'
  if (minutes < 60) return `${minutes}分钟`
  const hours = Math.floor(minutes / 60)
  const remainder = minutes % 60
  return remainder ? `${hours}小时${remainder}分` : `${hours}小时`
}
const formatWaterValue = (row) => row.value == null ? '-' : `${row.value}${row.unit ? ` ${row.unit}` : ''}`
const formatNutritionCalculation = (row) => row.calculationValue == null
  ? '-'
  : `${row.calculationValue}${row.calculationUnit ? ` ${row.calculationUnit}` : ''}`
const formatWeight = (value) => value == null ? '-' : `${(Number(value) * 100).toFixed(2)}%`
const formatWaterTarget = (row) => {
  const unit = row.unit ? ` ${row.unit}` : ''
  if (row.targetLower != null && row.targetUpper != null) return `${row.targetLower} - ${row.targetUpper}${unit}`
  if (row.targetLower != null) return `≥ ${row.targetLower}${unit}`
  if (row.targetUpper != null) return `≤ ${row.targetUpper}${unit}`
  return '-'
}

const createTaskFromQuality = () => {
  ElMessageBox.confirm('将当前数据质量异常生成设备运维任务？', '生成运维任务', {
    type: 'warning',
    confirmButtonText: '生成任务'
  }).then(async () => {
    const res = await createQualityTask({
      deviceId: rt.selectedDevice,
      dataType: rt.dataType,
      hours: 24
    })
    ElMessage.success(`运维任务已就绪：${res.data?.title || ''}`)
    router.push('/task')
  }).catch(() => {})
}

const defaultInvalidReason = flag => ({ C: 'calibration', M: 'maintenance', D: 'fault', T: 'fault', Td: 'fault' }[flag] || 'other')
const openDataReview = async row => {
  reviewTarget.value = row
  const currentDecision = ['valid', 'invalid', 'corrected'].includes(row.reviewStatus) ? row.reviewStatus : (row.flag === 'N' ? 'valid' : 'invalid')
  Object.assign(reviewForm, {
    decision: currentDecision,
    reasonCode: invalidReasonOptions.some(item => item.value === row.reviewReasonCode) ? row.reviewReasonCode : defaultInvalidReason(row.flag),
    reason: row.reviewReason || '',
    qcRecordId: row.reviewQcRecordId || null
  })
  reviewQcOptions.value = []
  if (correctionAvailable.value) {
    const res = await getQcRecords({ deviceId: hist.historyDevice, planCode: 'air_gas_zero', result: 'pass', page: 1, size: 100 })
    reviewQcOptions.value = (res.data?.records || []).filter(item => item.factorCode === row.factorCode)
  }
  dataReviewVisible.value = true
}

const saveDataReview = async () => {
  if (reviewForm.decision === 'invalid' && !reviewForm.reasonCode) return ElMessage.warning('请选择无效原因')
  if (reviewForm.decision === 'invalid' && !reviewForm.reason.trim()) return ElMessage.warning('请填写具体审核原因')
  if (reviewForm.decision === 'corrected' && !reviewForm.qcRecordId) return ElMessage.warning('请选择通过的零点检查记录')
  reviewSaving.value = true
  try {
    await reviewDeviceData(reviewTarget.value.id, { ...reviewForm })
    ElMessage.success('有效性审核已保存，原始监测值保持不变')
    dataReviewVisible.value = false
    await hist.loadHistoryData()
    if (rt.selectedDevice === hist.historyDevice) {
      await Promise.all([rt.loadRealtimeData(), loadQuality(), loadWaterQuality(), loadAirQuality()])
    }
  } finally {
    reviewSaving.value = false
  }
}

const openReviewHistory = async row => {
  reviewHistoryVisible.value = true
  reviewHistoryLoading.value = true
  try {
    const res = await getDeviceDataReviews(row.id)
    reviewHistory.value = res.data || []
  } finally {
    reviewHistoryLoading.value = false
  }
}

const historyDeviceSelected = computed(() => hist.historyDevice != null)

const historyFactors = computed(() => {
  if (!historyDeviceSelected.value) return fac.allFactors
  return deviceFactorOptions.value
})

const getHistoryFactorName = (factorCode) => {
  if (!factorCode) return '-'
  return historyFactors.value.find(f => f.code === factorCode)?.name
    || fac.allFactors.find(f => f.code === factorCode)?.name
    || factorCode
}

const onHistoryDeviceChange = async () => {
  hist.historyFactor = null
  hist.historyPage = 1
  if (!hist.historyDevice) {
    deviceFactorCodes.value = []
    deviceFactorOptions.value = []
    return
  }
  try {
    let data = []
    for (const type of ['realtime', 'minutely', 'hourly', 'daily']) {
      const res = await getDeviceDataByType(hist.historyDevice, type)
      data = res.data || []
      if (data.length > 0) {
        hist.historyDataType = type
        break
      }
    }
    const optionMap = new Map()
    data.forEach(d => {
      if (!d.factorCode || optionMap.has(d.factorCode)) return
      optionMap.set(d.factorCode, {
        code: d.factorCode,
        name: d.factorName || d.factorCode,
        unit: d.unit || ''
      })
    })
    deviceFactorOptions.value = [...optionMap.values()]
    deviceFactorCodes.value = deviceFactorOptions.value.map(f => f.code)
  } catch (e) {
    deviceFactorCodes.value = []
    deviceFactorOptions.value = []
  }
}

const trendVisible = ref(false)
const trendChartRef = ref()

const openTrend = (row) => {
  trendVisible.value = true
  nextTick(() => {
    trendChartRef.value?.open(rt.selectedDevice, row.factorCode, rt.dataType)
  })
}

const loadQuality = async () => {
  if (!rt.selectedDevice) {
    quality.value = null
    return
  }
  qualityLoading.value = true
  try {
    const res = await getDeviceQuality(rt.selectedDevice, { dataType: rt.dataType, hours: 24 })
    quality.value = res.data || null
  } catch (e) {
    console.error(e)
  } finally {
    qualityLoading.value = false
  }
}

const loadWaterQuality = async () => {
  if (!rt.selectedDevice || !isSurfaceWaterDevice.value) {
    waterQuality.value = null
    waterQualityDialogVisible.value = false
    return
  }
  waterQualityLoading.value = true
  try {
    const res = await getWaterQualityAssessment(rt.selectedDevice)
    waterQuality.value = res.data || null
  } catch (e) {
    waterQuality.value = null
    console.error(e)
  } finally {
    waterQualityLoading.value = false
  }
}

const loadAirQuality = async () => {
  if (!rt.selectedDevice || !isAmbientAirDevice.value) {
    airQuality.value = null
    airDailyQuality.value = null
    airQualityDialogVisible.value = false
    return
  }
  if (airDailyQuality.value?.deviceId !== rt.selectedDevice) airDailyQuality.value = null
  airQualityLoading.value = true
  try {
    const res = await getAirQualityIndex(rt.selectedDevice, { reportType: 'realtime' })
    airQuality.value = res.data || null
  } catch (e) {
    airQuality.value = null
    console.error(e)
  } finally {
    airQualityLoading.value = false
  }
}

const loadAirDailyQuality = async () => {
  if (!rt.selectedDevice || !isAmbientAirDevice.value) return
  airDailyLoading.value = true
  try {
    const res = await getAirQualityIndex(rt.selectedDevice, { reportType: 'daily' })
    airDailyQuality.value = res.data || null
  } catch (e) {
    airDailyQuality.value = null
    console.error(e)
  } finally {
    airDailyLoading.value = false
  }
}

const openAirQualityDialog = () => {
  airReportType.value = 'realtime'
  airQualityDialogVisible.value = true
}

const onAirReportTypeChange = (name) => {
  if (name === 'daily' && !airDailyQuality.value) loadAirDailyQuality()
}

const reloadRealtimeData = () => {
  rt.loadRealtimeData()
  loadQuality()
  loadWaterQuality()
  loadAirQuality()
}

const onRealtimeDeviceChange = () => {
  reloadRealtimeData()
}

const handleExportCSV = () => {
  const device = deviceStore.list.find(d => d.id === hist.historyDevice)
  const factor = historyFactors.value.find(f => f.code === hist.historyFactor)
    || fac.allFactors.find(f => f.code === hist.historyFactor)
  hist.exportCSV({
    stationName: device?.stationName || '',
    unit: factor?.unit || ''
  })
}

onMounted(async () => {
  await deviceStore.fetchAll()
  if (route.query.deviceId) {
    const deviceId = Number(route.query.deviceId)
    rt.selectedDevice = deviceId
    hist.historyDevice = deviceId
    reloadRealtimeData()
    onHistoryDeviceChange()
  }
  rt.startAutoRefresh()
  rt.setupWebSocket()
  qualityTimer = window.setInterval(() => {
    loadQuality()
    loadWaterQuality()
    loadAirQuality()
  }, 60000)
})

onBeforeUnmount(() => {
  if (qualityTimer) window.clearInterval(qualityTimer)
})
</script>

<style scoped>
.data-page {
  background: #fff;
  border-radius: 8px;
  padding: 20px;
}
.filter-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0;
}
.export-bar {
  display: flex;
  align-items: center;
  margin-top: 16px;
}
.export-bar :deep(.el-divider) {
  margin: 0;
}
.value-alarm {
  color: #f56c6c;
  font-weight: 700;
}
.quality-strip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 24px;
  min-height: 58px;
  margin-top: 16px;
  padding: 10px 0;
  border-top: 1px solid #ebeef5;
  border-bottom: 1px solid #ebeef5;
}
.water-assessment-strip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 24px;
  min-height: 58px;
  padding: 10px 0;
  border-bottom: 1px solid #ebeef5;
}
.air-quality-strip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 24px;
  min-height: 58px;
  padding: 10px 0;
  border-bottom: 1px solid #ebeef5;
}
.air-quality-strip :deep(.el-empty) {
  width: 100%;
  padding: 4px 0;
}
.aqi-overview {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 138px;
}
.aqi-value-line {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
}
.aqi-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 46px;
  height: 26px;
  padding: 0 8px;
  border-radius: 4px;
  font-size: 16px;
  line-height: 26px;
}
.air-primary-pollutants {
  min-width: 130px;
}
.air-detail-button {
  margin-left: auto;
}
.air-dialog-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 24px;
  margin-bottom: 12px;
  color: #606266;
  font-size: 13px;
}
.air-missing-note {
  margin-top: 12px;
  color: #e6a23c;
  font-size: 13px;
}
.water-assessment-strip :deep(.el-empty) {
  width: 100%;
  padding: 4px 0;
}
.water-class-value {
  display: flex;
  align-items: center;
  gap: 8px;
}
.water-class-value strong {
  font-size: 13px;
}
.water-limiting-factors {
  min-width: 150px;
  max-width: 260px;
}
.water-limiting-factors strong {
  overflow-wrap: anywhere;
}
.water-detail-button {
  margin-left: auto;
}
.water-dialog-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 24px;
  margin-bottom: 12px;
  color: #606266;
  font-size: 13px;
}
.quality-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 90px;
  font-size: 13px;
}
.quality-state {
  min-width: 100px;
}
.quality-label {
  color: #909399;
  font-size: 12px;
}
.quality-flags strong {
  color: #e6a23c;
  font-weight: 500;
}
.quality-detail-button {
  margin-left: auto;
}
.quality-basis {
  margin-bottom: 12px;
  padding: 9px 12px;
  background: #f5f7fa;
  color: #606266;
  font-size: 13px;
}
.cell-sub {
  margin-top: 3px;
  color: #909399;
  font-size: 12px;
}
.review-context {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 20px;
  margin-bottom: 18px;
  padding: 10px 12px;
  border: 1px solid #ebeef5;
  background: #f5f7fa;
  color: #606266;
  font-size: 13px;
}
.review-context strong {
  color: #303133;
}
</style>
