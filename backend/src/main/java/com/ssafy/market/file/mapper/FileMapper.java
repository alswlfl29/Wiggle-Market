package com.ssafy.market.file.mapper;

import com.ssafy.market.file.domain.FileInsertCommand;
import com.ssafy.market.file.domain.StoredFileRecord;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FileMapper {

  void insertFile(FileInsertCommand command);

  Optional<StoredFileRecord> findById(@Param("fileId") long fileId);

  List<StoredFileRecord> findByIds(@Param("fileIds") List<Long> fileIds);

  boolean existsPublicTradePostImage(@Param("fileId") long fileId);

  boolean existsPublicProductImage(@Param("fileId") long fileId);

  List<String> findBuyerOrderSnapshotCandidates(
      @Param("buyerId") long buyerId, @Param("fileIdPattern") String fileIdPattern);
}
