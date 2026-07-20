package com.zhongli.yunwei.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhongli.yunwei.entity.QcRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface QcRecordMapper extends BaseMapper<QcRecord> {
    @Select("""
            SELECT qr.*
            FROM qc_record qr
            WHERE qr.performed_at >= #{since}
              AND qr.id = (
                SELECT q2.id FROM qc_record q2
                WHERE q2.device_id = qr.device_id
                  AND q2.plan_code = qr.plan_code
                  AND q2.factor_code = qr.factor_code
                ORDER BY q2.performed_at DESC, q2.id DESC
                LIMIT 1
              )
            """)
    List<QcRecord> selectLatestForDue(@Param("since") LocalDateTime since);
}
