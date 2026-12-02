declare module '@qiun/ucharts' {
  export interface UChartsSeriesItem {
    name: string
    data: Array<number | null>
    color?: string
    connectNulls?: boolean
  }

  export interface UChartsConfig {
    type: 'line' | 'column' | 'area'
    context: UniApp.CanvasContext
    width: number
    height: number
    categories: string[]
    series: UChartsSeriesItem[]
    animation?: boolean
    background?: string
    color?: string[]
    padding?: [number, number, number, number]
    dataLabel?: boolean
    dataPointShape?: boolean
    legend?: {
      show?: boolean
    }
    xAxis?: {
      disableGrid?: boolean
      itemCount?: number
      fontColor?: string
      fontSize?: number
      axisLineColor?: string
    }
    yAxis?: {
      gridType?: 'solid' | 'dash'
      gridColor?: string
      splitNumber?: number
      data?: Array<{
        min?: number
        max?: number
        tofix?: number
      }>
    }
    extra?: {
      line?: {
        type?: 'straight' | 'curve'
        width?: number
        activeType?: 'hollow' | 'solid'
      }
      tooltip?: {
        showBox?: boolean
        showArrow?: boolean
      }
    }
  }

  export interface UChartsUpdateData {
    categories: string[]
    series: UChartsSeriesItem[]
  }

  export default class UCharts {
    constructor(config: UChartsConfig)
    updateData(data: UChartsUpdateData): void
    showToolTip(e: unknown, option?: { format?: (item: { name: string; data: number | null }, category: string) => string }): void
    touchLegend(e: unknown): void
  }
}
