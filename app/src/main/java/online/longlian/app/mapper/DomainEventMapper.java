package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.DomainEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * <p>
 * 领域事件表（不可变事件流水） Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 
 */
@Mapper
public interface DomainEventMapper extends BaseMapper<DomainEvent> {

}
