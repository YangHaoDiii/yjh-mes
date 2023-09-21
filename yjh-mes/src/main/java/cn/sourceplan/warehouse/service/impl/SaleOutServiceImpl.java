package cn.sourceplan.warehouse.service.impl;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import cn.hutool.core.util.NumberUtil;
import cn.sourceplan.common.domain.SysCodeRule;
import cn.sourceplan.common.service.ISysCodeRuleService;
import cn.sourceplan.finance.domain.SaleOutAccountBill;
import cn.sourceplan.finance.domain.SaleOutAccountEntry;
import cn.sourceplan.finance.service.ISaleOutAccountBillService;
import cn.sourceplan.production.domain.WorkOrder;
import cn.sourceplan.production.mapper.WorkOrderMapper;
import cn.sourceplan.warehouse.mapper.SaleOutEntryMapper;
import cn.sourceplan.warehouse.mapper.SaleOutMapper;
import cn.sourceplan.sale.domain.SalOrderEntry;
import cn.sourceplan.sale.mapper.SalOrderEntryMapper;
import cn.sourceplan.sale.mapper.SalOrderMapper;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Map;

import cn.sourceplan.common.utils.StringUtils;
import org.springframework.transaction.annotation.Transactional;
import cn.sourceplan.warehouse.domain.SaleOutEntry;
import cn.sourceplan.warehouse.domain.SaleOut;
import cn.sourceplan.warehouse.service.ISaleOutService;

/**
 * 销售出库单主表Service业务层处理
 *
 * @author jinzhong
 * @date 2023-06-26
 */
@Service
public class SaleOutServiceImpl implements ISaleOutService
{
    @Autowired
    private SaleOutMapper saleOutMapper;

    @Autowired
    private SaleOutEntryMapper saleOutEntryMapper;

    @Autowired
    private WorkOrderMapper workOrderMapper;

    @Autowired
    private SalOrderMapper salOrderMapper;

    @Autowired
    private SalOrderEntryMapper salOrderEntryMapper;
    @Autowired
    private ISysCodeRuleService sysCodeRuleService;

    @Autowired
    private ISaleOutAccountBillService saleOutAccountBillService;


    /**
     * 查询销售出库单主表
     *
     * @param id 销售出库单主表主键
     * @return 销售出库单主表
     */
    @Override
    public SaleOut selectSaleOutById(Long id)
    {
        return saleOutMapper.selectSaleOutById(id);
    }

    /**
     * 查询销售出库单主表列表
     *
     * @param saleOut 销售出库单主表
     * @return 销售出库单主表
     */
    @Override
    public List<SaleOut> selectSaleOutList(SaleOut saleOut)
    {
        String[] outTimeQuery = saleOut.getOutTimeQuery();
        if (outTimeQuery!=null&&outTimeQuery.length>0){
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            Map<String,Object> map = saleOut.getParams();
            map.put("outTimeStart",outTimeQuery[0]);
            if(outTimeQuery.length>1){
                map.put("outTimeEnd",outTimeQuery[1]);
            }else{
                String format = sdf.format(new Date());
                map.put("outTimeEnd",format);
            }
        }
        return saleOutMapper.selectSaleOutList(saleOut);
    }

    /**
     * 新增销售出库单主表
     *
     * @param saleOut 销售出库单主表
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int insertSaleOut(SaleOut saleOut)
    {

        //如果编号为null,则自动为其生成编号
        if ( StringUtils.isBlank(saleOut.getNumber()) ){
            SysCodeRule queryDomain  = new SysCodeRule();
            queryDomain.setBasicDomain("SaleOut");
            List<SysCodeRule> sysCodeRules = sysCodeRuleService.selectSysCodeRuleList(queryDomain);
            String number = sysCodeRuleService.queryNewCodeById(sysCodeRules.get(0).getId(),true);
            saleOut.setNumber(number);
        }

        int rows = saleOutMapper.insert(saleOut);
        insertSaleOutEntry(saleOut);

        //生成销售出库对账单
        SaleOutAccountBill saleOutAccountBill = generationAccoutBill(saleOut);
        if(saleOutAccountBill!=null){
            saleOutAccountBillService.insertSaleOutAccountBill(saleOutAccountBill);
        }
        return rows;
    }

    private SaleOutAccountBill generationAccoutBill(SaleOut saleOut) {
        //封装表头
        SaleOutAccountBill saleOutAccountBill = new SaleOutAccountBill();
        saleOutAccountBill.setSaleOutNumber(saleOut.getNumber());
        saleOutAccountBill.setSaleOutId(saleOut.getId());
        saleOutAccountBill.setChecker(saleOut.getChecker());
        saleOutAccountBill.setCheckDate(saleOut.getCheckDate());
        saleOutAccountBill.setCustomerId(saleOut.getCustomerId());
        saleOutAccountBill.setCustomerName(saleOut.getCustomerName());
        saleOutAccountBill.setKeeperId(saleOut.getKeeperId());
        saleOutAccountBill.setKeeperName(saleOut.getKeeperName());
        saleOutAccountBill.setLogisticsInfo(saleOut.getLogisticsInfo());
        saleOutAccountBill.setOutTime(saleOut.getOutTime());
        saleOutAccountBill.setStatus("A");
        saleOutAccountBill.setMethod(saleOut.getMethod());
        saleOutAccountBill.setInvoiceMark(saleOut.getInvoiceMark());
        saleOutAccountBill.setShipLocation(saleOut.getShipLocation());
        //封装表体
        List<SaleOutEntry> saleOutEntryList = saleOut.getSaleOutEntryList();
        List<SaleOutAccountEntry> list = new ArrayList<>();
        //表头标准总金额
        BigDecimal standardAmount = new BigDecimal(0.0);
        //表头销售金额
        BigDecimal saleAmount = new BigDecimal(0.0);


        for (int i = 0; i < saleOutEntryList.size(); i++) {
            SaleOutEntry saleOutEntry = saleOutEntryList.get(i);
            //获取订单子表
            SalOrderEntry salOrderEntry = salOrderEntryMapper.selectById(saleOutEntry.getSaleOrderEntryId());
            if(salOrderEntry==null){
                continue;
            }
            BigDecimal quantity = saleOutEntry.getQuantity();
            SaleOutAccountEntry saleOutAccountEntry = new SaleOutAccountEntry();
            saleOutAccountEntry.setMaterialId(saleOutEntry.getMaterialId());
            saleOutAccountEntry.setMaterialNumber(saleOutEntry.getMaterialNumber());
            saleOutAccountEntry.setMaterialName(saleOutEntry.getMaterialName());
            saleOutAccountEntry.setSpecification(saleOutEntry.getSpecification());
            saleOutAccountEntry.setMaterialUnitId(saleOutEntry.getMaterialUnitId());
            saleOutAccountEntry.setMaterialUnitName(saleOutEntry.getMaterialUnitName());
            saleOutAccountEntry.setQuantity(quantity);
            saleOutAccountEntry.setSort(i+1);
            saleOutAccountEntry.setRemark(saleOutEntry.getRemark());
            saleOutAccountEntry.setExtendField(saleOutEntry.getExtendField());
            //标准单价
            BigDecimal price = salOrderEntry.getPrice();
            saleOutAccountEntry.setStandardPrice(price);
            //标准金额
            BigDecimal standardAmountE = NumberUtil.mul(quantity, price);
            saleOutAccountEntry.setStandardAmount(standardAmountE);
            standardAmount=standardAmount.add(standardAmountE);
            //销售单价
            BigDecimal taxPrice = salOrderEntry.getTaxPrice();
            saleOutAccountEntry.setSalePrice(taxPrice);
            //销售金额
            BigDecimal totalTaxPriceE = salOrderEntry.getTotalTaxPrice();
            saleOutAccountEntry.setSaleAmount(totalTaxPriceE);
            saleAmount = saleAmount.add(totalTaxPriceE);
            //折扣金额 = 销售金额 -标准金额
            saleOutAccountEntry.setDiscountAmount(NumberUtil.sub(totalTaxPriceE,standardAmountE));
            //折扣率
            saleOutAccountEntry.setDiscountRate(salOrderEntry.getDiscount());
            list.add(saleOutAccountEntry);
        }

        if(list.size()==0){
            return null;
        }

        //表头封装合计
        //标准金额
        saleOutAccountBill.setStandardAmount(standardAmount);
        //销售金额
        saleOutAccountBill.setSaleAmount(saleAmount);
        //折扣金额 = 销售金额 -标准金额
        saleOutAccountBill.setDiscountAmount(NumberUtil.sub(saleAmount,standardAmount));
        //折扣率 = （（销售金额/标准金额）-1）*100
        BigDecimal div = new BigDecimal(0.0);
        if(standardAmount.compareTo(new BigDecimal(0.0))!=0){
            div=NumberUtil.div(saleAmount, standardAmount);
        }
        BigDecimal discountRate = NumberUtil.mul(NumberUtil.sub(div, 1), 100);
        saleOutAccountBill.setDiscountRate(discountRate.doubleValue());
        saleOutAccountBill.setSaleOutAccountEntryList(list);
        return saleOutAccountBill;
    }

    /**
     * 修改销售出库单主表
     *
     * @param saleOut 销售出库单主表
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int updateSaleOut(SaleOut saleOut)
    {
        saleOutMapper.deleteSaleOutEntryByMainId(saleOut.getId());
        insertSaleOutEntry(saleOut);
        return saleOutMapper.updateById(saleOut);
    }

    /**
     * 批量删除销售出库单主表
     *
     * @param ids 需要删除的销售出库单主表主键
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int deleteSaleOutByIds(Long[] ids)
    {
        saleOutMapper.deleteSaleOutEntryByMainIds(ids);
        return saleOutMapper.deleteSaleOutByIds(ids);
    }

    /**
     * 删除销售出库单主表信息
     *
     * @param id 销售出库单主表主键
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int deleteSaleOutById(Long id)
    {
        saleOutMapper.deleteSaleOutEntryByMainId(id);
        return saleOutMapper.deleteSaleOutById(id);
    }

    /**
     * 新增销售出库子表信息
     *
     * @param saleOut 销售出库单主表对象
     */
    public void insertSaleOutEntry(SaleOut saleOut)
    {
        List<SaleOutEntry> saleOutEntryList = saleOut.getSaleOutEntryList();
        Long id = saleOut.getId();
        if (StringUtils.isNotNull(saleOutEntryList))
        {
            List<SaleOutEntry> list = new ArrayList<SaleOutEntry>();
            for (SaleOutEntry saleOutEntry : saleOutEntryList)
            {
                Long saleOrderEntryId = saleOutEntry.getSaleOrderEntryId();
                //如果该出库单由销售订单下推生成，则需要回写销售订单
                if(saleOrderEntryId!=null&&saleOrderEntryId!=0){

                    SalOrderEntry salOrderEntry = salOrderEntryMapper.selectById(saleOrderEntryId);
                    //子表发货日期  deliveryDate
                    //主表状态 判断是部分发货还是已全部发货 C全部发货  E部分发货
                    Float aFloat = salOrderMapper.selectSaleOutQuantity(salOrderEntry.getId());
                    salOrderEntry.setSaleOutQuantity(aFloat==null?0F:aFloat);
                    salOrderEntry.setDeliveryDate(saleOut.getOutTime());
                    BigDecimal quantity = salOrderEntry.getQuantity();
                    quantity=quantity.subtract(saleOutEntry.getQuantity());
                    BigDecimal bFloat = new BigDecimal(aFloat==null?0F:aFloat);
                    salOrderEntry.setStatus(quantity.compareTo(bFloat)==1?"E":"C");
                    salOrderEntryMapper.updateById(salOrderEntry);

                    //回写生产订单状态为已发货状态 F
                    //"sourceInfo": "{\"saleOrderEntryId\":[12,13]}"
                    QueryWrapper<WorkOrder> qw = new QueryWrapper<>();
                    qw.like("source_info",","+saleOrderEntryId+",").or();
                    qw.likeLeft("source_info",","+saleOrderEntryId+"]}").or();
                    qw.likeRight("source_info","{\"saleOrderEntryId\":["+saleOrderEntryId+",").or();
                    qw.eq("source_info","{\"saleOrderEntryId\":["+saleOrderEntryId+"]}");

                    List<WorkOrder> workOrderList = workOrderMapper.selectList(qw);
                    for (int i = 0; i < workOrderList.size(); i++) {
                        WorkOrder workOrder = workOrderList.get(i);
                        workOrder.setProStatus("F");
                        workOrder.setRealFinishDate(saleOut.getOutTime());
                        workOrderMapper.updateById(workOrder);
                    }
                }
                JSONObject extendFieldJson = saleOutEntry.getExtendFieldJson();
                if(extendFieldJson==null){
                    extendFieldJson=JSONObject.parseObject("{}");
                }
                saleOutEntry.setExtendField(extendFieldJson.toJSONString());
                saleOutEntry.setMainId(id);
                list.add(saleOutEntry);
            }
            if (list.size() > 0)
            {
                saleOutEntryMapper.insertBatchSomeColumn(list);
            }
        }
    }
}
