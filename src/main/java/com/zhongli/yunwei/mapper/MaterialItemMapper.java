package com.zhongli.yunwei.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhongli.yunwei.entity.MaterialItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MaterialItemMapper extends BaseMapper<MaterialItem> {
    @Select("SELECT * FROM material_item WHERE id = #{id} FOR UPDATE")
    MaterialItem selectByIdForUpdate(Long id);
}
