-- 모노레포 등에서 repoPath 아래 특정 하위 폴더만 분석하도록 subPath 를 둔다 (null 이면 전체)
alter table project add column sub_path varchar(1024);
