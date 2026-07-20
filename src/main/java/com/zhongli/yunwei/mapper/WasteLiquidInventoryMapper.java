package com.zhongli.yunwei.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhongli.yunwei.entity.WasteLiquidInventory;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WasteLiquidInventoryMapper extends BaseMapper<WasteLiquidInventory> {
    @Insert("""
            INSERT INTO waste_liquid_inventory(station_id, waste_type, unit, quantity, updated_at)
            VALUES(#{stationId}, #{wasteType}, #{unit}, 0, NOW())
            ON DUPLICATE KEY UPDATE id = id
            """)
    void ensureRow(@Param("stationId") Long stationId,
                   @Param("wasteType") String wasteType,
                   @Param("unit") String unit);

    @Select("""
            SELECT * FROM waste_liquid_inventory
            WHERE station_id = #{stationId} AND waste_type = #{wasteType} AND unit = #{unit}
            FOR UPDATE
            """)
    WasteLiquidInventory selectForUpdate(@Param("stationId") Long stationId,
                                         @Param("wasteType") String wasteType,
                                         @Param("unit") String unit);
}
