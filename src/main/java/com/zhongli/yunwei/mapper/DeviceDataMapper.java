package com.zhongli.yunwei.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhongli.yunwei.entity.DeviceData;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DeviceDataMapper extends BaseMapper<DeviceData> {

    @Select("SELECT * FROM device_data WHERE device_id = #{deviceId} " +
            "AND data_type IN ('realtime', 'minutely', 'hourly', 'daily') " +
            "ORDER BY data_time DESC, id DESC LIMIT 1")
    DeviceData selectLatestByDeviceId(@Param("deviceId") Long deviceId);

    @Select("SELECT * FROM device_data WHERE device_id = #{deviceId} AND data_type = #{dataType} " +
            "ORDER BY data_time DESC, id DESC LIMIT 1")
    DeviceData selectLatestByDeviceIdAndType(@Param("deviceId") Long deviceId,
                                              @Param("dataType") String dataType);

    @Select({
            "<script>",
            "SELECT id, device_id, mn, data_time, cn_code, data_type, flag, raw_message, created_at",
            "FROM (",
            "  SELECT d.*, ROW_NUMBER() OVER (PARTITION BY d.device_id ORDER BY d.data_time DESC, d.id DESC) AS row_num",
            "  FROM device_data d",
            "  WHERE d.device_id IN",
            "  <foreach collection='deviceIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "    AND d.data_type IN ('realtime', 'minutely', 'hourly', 'daily')",
            ") latest WHERE row_num = 1",
            "</script>"
    })
    List<DeviceData> selectLatestByDeviceIds(@Param("deviceIds") List<Long> deviceIds);
}
