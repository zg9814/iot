package com.zhongli.yunwei.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DeviceDataRtdMapper extends BaseMapper<DeviceDataRtd> {

    @Select("SELECT * FROM device_data_rtd WHERE data_id = #{dataId} ORDER BY factor_code")
    List<DeviceDataRtd> selectByDataId(@Param("dataId") Long dataId);

    @Select({
            "<script>",
            "SELECT * FROM device_data_rtd WHERE data_id IN",
            "<foreach collection='dataIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "ORDER BY data_id, factor_code",
            "</script>"
    })
    List<DeviceDataRtd> selectByDataIds(@Param("dataIds") List<Long> dataIds);
}
