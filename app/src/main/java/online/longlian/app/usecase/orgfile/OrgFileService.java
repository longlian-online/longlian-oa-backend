package online.longlian.app.usecase.orgfile;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDiscardParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileDownloadParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntriesResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionParamsBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileExpansionResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileListParamsBO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 组织文件服务门面：将浏览、下载展开与弃置职责分别委托给同包协作类。
 */
@Service
@RequiredArgsConstructor
public class OrgFileService {

    public static final int PAGE_SIZE = 50;

    private final OrgFileBrowseHandler browseHandler;
    private final OrgFileDownloadHandler downloadHandler;
    private final OrgFileDiscardHandler discardHandler;

    public OrgFileEntriesResultBO list(OrgFileListParamsBO params) {
        return browseHandler.list(params);
    }

    public ProjectAttachmentDownloadResultBO download(OrgFileDownloadParamsBO params) {
        return downloadHandler.download(params);
    }

    public OrgFileExpansionResultBO expand(OrgFileExpansionParamsBO params) {
        return downloadHandler.expand(params);
    }

    @Transactional
    public void discard(OrgFileDiscardParamsBO params) {
        discardHandler.discard(params);
    }
}
