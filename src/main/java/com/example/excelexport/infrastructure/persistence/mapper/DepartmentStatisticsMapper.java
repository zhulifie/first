package com.example.excelexport.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.infrastructure.persistence.dataobject.DepartmentStatisticsDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 部门统计报表的 SQL。
 *
 * <p>总数：子查询先按部门分组，外层再 COUNT，得到的是分组后的行数。
 * 不用 MyBatis-Plus 分页插件自动生成的 count，它对 GROUP BY 可能算成明细行数。
 *
 * <p>分页：GROUP BY 之后 ORDER BY department（department 唯一确定一组），
 * LIMIT 由分页插件根据 {@link Page} 参数追加；调用方传 {@code new Page<>(pageNo, pageSize, false)} 关掉插件自带的 count。
 */
@Mapper
public interface DepartmentStatisticsMapper {

    @Select("<script>"
            + "SELECT COUNT(*) FROM ("
            + " SELECT department FROM company_employee"
            + " <where>"
            + "  <if test='query != null and query.name != null and query.name != \"\"'> AND name LIKE CONCAT('%', #{query.name}, '%') </if>"
            + "  <if test='query != null and query.department != null and query.department != \"\"'> AND department = #{query.department} </if>"
            + "  <if test='query != null and query.position != null and query.position != \"\"'> AND position = #{query.position} </if>"
            + "  <if test='query != null and query.gender != null'> AND gender = #{query.gender} </if>"
            + "  <if test='query != null and query.status != null'> AND status = #{query.status} </if>"
            + " </where>"
            + " GROUP BY department"
            + ") t"
            + "</script>")
    Long countDepartmentGroups(@Param("query") EmployeeExportQuery query);

    @Select("<script>"
            + "SELECT department AS department, COUNT(*) AS employee_count, SUM(salary) AS salary_sum"
            + " FROM company_employee"
            + " <where>"
            + "  <if test='query != null and query.name != null and query.name != \"\"'> AND name LIKE CONCAT('%', #{query.name}, '%') </if>"
            + "  <if test='query != null and query.department != null and query.department != \"\"'> AND department = #{query.department} </if>"
            + "  <if test='query != null and query.position != null and query.position != \"\"'> AND position = #{query.position} </if>"
            + "  <if test='query != null and query.gender != null'> AND gender = #{query.gender} </if>"
            + "  <if test='query != null and query.status != null'> AND status = #{query.status} </if>"
            + " </where>"
            + " GROUP BY department"
            + " ORDER BY department"
            + "</script>")
    List<DepartmentStatisticsDO> selectDepartmentGroupPage(Page<DepartmentStatisticsDO> page,
                                                           @Param("query") EmployeeExportQuery query);
}
